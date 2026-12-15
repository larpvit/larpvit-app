//! A campus Moodle, read the way its dashboard reads it: sign in with the web form, then ask
//! for the timeline's upcoming deadlines. VIT's Moodle has the mobile app's web services
//! turned off, so there's no token sign-in. Only reads: the sign-in form and that one call are
//! all it ever sends. As on Android.

use crate::vtop::client::http_builder;
use reqwest_cookie_store::{CookieStore, CookieStoreMutex};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::sync::Arc;

/// The campus Moodle for a campus id, where larpVIT knows one.
pub fn base_for(campus: &str) -> Option<&'static str> {
    match campus {
        "chennai" => Some("https://lms.vit.ac.in"),
        _ => None,
    }
}

/// Something due on Moodle; `due` is seconds since 1970.
#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct Deadline {
    pub id: i64,
    pub name: String,
    pub course: String,
    pub due: i64,
    pub url: String,
    pub kind: String,
    pub action: String,
}

#[derive(Debug, PartialEq)]
pub enum MoodleError {
    /// Moodle turned the username or password down.
    Login(String),
    /// The session ended; sign in again.
    SignedOut,
    Other(String),
}

impl std::fmt::Display for MoodleError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            MoodleError::Login(m) => write!(f, "{m}"),
            MoodleError::SignedOut => write!(f, "Moodle signed you out."),
            MoodleError::Other(m) => write!(f, "{m}"),
        }
    }
}

const WRONG: &str = "Moodle didn't take that username and password.";
const UNREACHABLE: &str = "Couldn't reach Moodle. Check your connection and try again.";

pub struct Moodle {
    http: reqwest::Client,
    jar: Arc<CookieStoreMutex>,
    base: String,
    pub sesskey: Option<String>,
}

impl Moodle {
    pub fn new(base: &str) -> Moodle {
        let jar = Arc::new(CookieStoreMutex::new(CookieStore::default()));
        let http = http_builder()
            .cookie_provider(jar.clone())
            .connect_timeout(std::time::Duration::from_secs(15))
            .timeout(std::time::Duration::from_secs(30))
            .build()
            .expect("http client");
        Moodle { http, jar, base: base.trim_end_matches('/').to_string(), sesskey: None }
    }

    fn url(&self, path: &str) -> String {
        format!("{}{path}", self.base)
    }

    /// The final address after redirects, and the body.
    async fn text(&self, req: reqwest::RequestBuilder) -> Result<(reqwest::Url, String), MoodleError> {
        let res = req.send().await.map_err(|_| MoodleError::Other(UNREACHABLE.into()))?;
        if !res.status().is_success() {
            return Err(MoodleError::Other(format!("Moodle answered {}", res.status().as_u16())));
        }
        let at = res.url().clone();
        Ok((at, crate::vtop::client::limited_text(res).await.map_err(|_| MoodleError::Other(UNREACHABLE.into()))?))
    }

    pub async fn login(&mut self, username: &str, password: &str) -> Result<(), MoodleError> {
        if let Ok(mut j) = self.jar.lock() {
            j.clear();
        }
        self.sesskey = None;
        let (_, page) = self.text(self.http.get(self.url("/login/index.php"))).await?;
        let token = between(&page, "name=\"logintoken\" value=\"", "\"").unwrap_or_default();
        let form = [("anchor", ""), ("logintoken", token.as_str()), ("username", username.trim()), ("password", password)];
        let (at, body) = self.text(self.http.post(self.url("/login/index.php")).form(&form)).await?;
        if at.path().starts_with("/login/") {
            let why = between(&body, "id=\"loginerrormessage\"", "<").and_then(|s| s.split_once('>').map(|(_, m)| m.trim().to_string())).filter(|m| !m.is_empty() && !m.to_lowercase().contains("invalid"));
            return Err(MoodleError::Login(why.unwrap_or_else(|| WRONG.into())));
        }
        let key = match sesskey_in(&body) {
            Some(k) => k,
            None => sesskey_in(&self.text(self.http.get(self.url("/my/"))).await?.1).ok_or_else(|| MoodleError::Other("Moodle signed you in but didn't give a session key.".into()))?,
        };
        self.sesskey = Some(key);
        Ok(())
    }

    /// What's due from `from` to `to` (seconds since 1970), soonest first.
    pub async fn deadlines(&self, from: i64, to: i64) -> Result<Vec<Deadline>, MoodleError> {
        let key = self.sesskey.clone().ok_or(MoodleError::SignedOut)?;
        let call = serde_json::json!([{ "index": 0, "methodname": "core_calendar_get_action_events_by_timesort",
            "args": { "limitnum": 50, "timesortfrom": from, "timesortto": to, "limittononsuspendedevents": true } }]);
        let req = self.http.post(self.url("/lib/ajax/service.php"))
            .query(&[("sesskey", key.as_str()), ("info", "core_calendar_get_action_events_by_timesort")])
            .json(&call);
        parse_deadlines(&self.text(req).await?.1)
    }

    /// Cookies and the session key, for the app to keep encrypted.
    pub fn export_session(&self) -> Option<String> {
        let key = self.sesskey.as_ref()?;
        let mut cookies = vec![];
        self.jar.lock().ok()?.save_incl_expired_and_nonpersistent_json(&mut cookies).ok()?;
        Some(serde_json::json!({ "key": key, "cookies": String::from_utf8_lossy(&cookies) }).to_string())
    }

    pub fn restore_session(&mut self, saved: &str) {
        let Ok(v) = serde_json::from_str::<Value>(saved) else { return };
        let (Some(key), Some(cookies)) = (v["key"].as_str(), v["cookies"].as_str()) else { return };
        if let (Ok(store), Ok(mut jar)) = (CookieStore::load_all(cookies.as_bytes(), |c| serde_json::from_str(c)), self.jar.lock()) {
            *jar = store;
            self.sesskey = Some(key.to_string());
        }
    }
}

fn between(text: &str, start: &str, end: &str) -> Option<String> {
    let i = text.find(start)? + start.len();
    let j = text[i..].find(end)? + i;
    Some(text[i..j].to_string())
}

pub fn sesskey_in(html: &str) -> Option<String> {
    between(html, "\"sesskey\":\"", "\"").filter(|k| !k.is_empty() && k.chars().all(|c| c.is_ascii_alphanumeric()))
}

/// The timeline call's answer as deadlines; `SignedOut` when Moodle says the session is gone.
pub fn parse_deadlines(body: &str) -> Result<Vec<Deadline>, MoodleError> {
    let v: Value = serde_json::from_str(body).map_err(|_| if body.to_lowercase().contains("login") { MoodleError::SignedOut } else { MoodleError::Other("Moodle's answer couldn't be read.".into()) })?;
    let first = v.get(0).ok_or_else(|| MoodleError::Other("Moodle's answer couldn't be read.".into()))?;
    if first["error"].as_bool() == Some(true) {
        let code = first["exception"]["errorcode"].as_str().unwrap_or_default();
        if code.contains("login") || code == "invalidsesskey" {
            return Err(MoodleError::SignedOut);
        }
        return Err(MoodleError::Other(first["exception"]["message"].as_str().unwrap_or("Moodle said no.").to_string()));
    }
    let s = |e: &Value, k: &str| e[k].as_str().unwrap_or_default().trim().to_string();
    let mut out: Vec<Deadline> = first["data"]["events"].as_array().map(|a| a.as_slice()).unwrap_or_default().iter().filter_map(|e| {
        let name = Some(s(e, "activityname")).filter(|n| !n.is_empty()).unwrap_or_else(|| s(e, "name"));
        let course = Some(s(&e["course"], "fullname")).filter(|n| !n.is_empty()).unwrap_or_else(|| s(&e["course"], "shortname"));
        Some(Deadline { id: e["id"].as_i64()?, name, course, due: e["timesort"].as_i64()?, url: s(e, "url"), kind: s(e, "modulename"), action: s(&e["action"], "name") })
    }).collect();
    out.sort_by_key(|d| d.due);
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    use tokio::net::TcpListener;

    /// A scripted Moodle on localhost: the sign-in form, then the timeline. Never the real one.
    async fn serve() -> String {
        let l = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = l.local_addr().unwrap();
        tokio::spawn(async move {
            loop {
                let Ok((mut s, _)) = l.accept().await else { return };
                tokio::spawn(async move {
                    let mut buf = vec![0u8; 65536];
                    let mut got = 0;
                    // Read the head, then as much body as Content-Length says.
                    loop {
                        let n = s.read(&mut buf[got..]).await.unwrap_or(0);
                        if n == 0 { break; }
                        got += n;
                        let text = String::from_utf8_lossy(&buf[..got]).to_string();
                        if let Some(h) = text.find("\r\n\r\n") {
                            let len = text.to_lowercase().split("content-length:").nth(1).and_then(|r| r.split("\r\n").next()).and_then(|n| n.trim().parse::<usize>().ok()).unwrap_or(0);
                            if got >= h + 4 + len { break; }
                        }
                    }
                    let req = String::from_utf8_lossy(&buf[..got]).to_string();
                    let line = req.lines().next().unwrap_or_default().to_string();
                    let (status, extra, body) = if line.starts_with("GET /login/index.php") {
                        ("200 OK", "Set-Cookie: MoodleSession=pre; Path=/\r\n".to_string(), r#"<form><input type="hidden" name="logintoken" value="tok123"></form>"#.to_string())
                    } else if line.starts_with("POST /login/index.php") {
                        if req.contains("password=right") && req.contains("logintoken=tok123") {
                            ("303 See Other", "Location: /my/\r\nSet-Cookie: MoodleSession=in; Path=/\r\n".to_string(), String::new())
                        } else {
                            ("303 See Other", "Location: /login/index.php?error=1\r\n".to_string(), String::new())
                        }
                    } else if line.starts_with("GET /my/") {
                        ("200 OK", String::new(), r#"<script>M.cfg = {"sesskey":"KEY42"};</script>"#.to_string())
                    } else if line.starts_with("POST /lib/ajax/service.php?sesskey=KEY42") && req.contains("MoodleSession=in") {
                        ("200 OK", String::new(), r#"[{"error":false,"data":{"events":[{"id":7,"name":"Lab record is due","activityname":"Lab record","course":{"fullname":"Data Structures"},"timesort":1765900000,"url":"u","modulename":"assign","action":{"name":"Add submission"}},{"id":5,"name":"Quiz 1 closes","activityname":"","course":{"shortname":"BCSE202L"},"timesort":1765800000,"url":"","modulename":"quiz","action":null}]}}]"#.to_string())
                    } else if line.starts_with("POST /lib/ajax/service.php") {
                        ("200 OK", String::new(), r#"[{"error":true,"exception":{"message":"timed out","errorcode":"servicerequireslogin"}}]"#.to_string())
                    } else {
                        ("404 Not Found", String::new(), String::new())
                    };
                    let reply = format!("HTTP/1.1 {status}\r\n{extra}Content-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len());
                    let _ = s.write_all(reply.as_bytes()).await;
                });
            }
        });
        format!("http://{addr}")
    }

    #[tokio::test]
    async fn signs_in_with_the_forms_token_and_reads_the_timeline() {
        let base = serve().await;
        let mut m = Moodle::new(&base);
        assert_eq!(m.login("21BCE1234", "wrong").await, Err(MoodleError::Login(WRONG.into())));
        m.login("21BCE1234", "right").await.unwrap();
        assert_eq!(m.sesskey.as_deref(), Some("KEY42"));
        let list = m.deadlines(0, 1766000000).await.unwrap();
        assert_eq!(list.iter().map(|d| d.id).collect::<Vec<_>>(), vec![5, 7]);
        assert_eq!(list[0].course, "BCSE202L");
        assert_eq!(list[1].name, "Lab record");
        assert_eq!(list[1].action, "Add submission");

        // The saved session comes back; a stale key is told apart.
        let mut again = Moodle::new(&base);
        again.restore_session(&m.export_session().unwrap());
        assert_eq!(again.deadlines(0, 1766000000).await.unwrap().len(), 2);
        again.sesskey = Some("OLD".into());
        assert_eq!(again.deadlines(0, 1766000000).await, Err(MoodleError::SignedOut));
    }
}
