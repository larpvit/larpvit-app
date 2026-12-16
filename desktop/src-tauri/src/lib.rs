pub mod moodle;
pub mod store;
pub mod sync;
pub mod vtop;

use base64::Engine;
use serde_json::{json, Value};
use std::collections::BTreeMap;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use store::Store;
use sync::{Choices, Snapshot};
#[cfg(desktop)]
use tauri::menu::{Menu, MenuItem};
#[cfg(desktop)]
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::Emitter;
use tauri::{Manager, State};
#[cfg(desktop)]
use tauri_plugin_autostart::{MacosLauncher, ManagerExt};
use tauri_plugin_notification::NotificationExt;
use tokio::sync::Mutex;
use vtop::captcha::Solver;
use vtop::client::{campus, http_builder, Consent, VtopError, Vtop};

#[cfg(has_private_data)]
const MODEL: Option<&[u8]> = Some(include_bytes!(concat!(env!("OUT_DIR"), "/captcha_model.bin")));
#[cfg(not(has_private_data))]
const MODEL: Option<&[u8]> = None;
#[cfg(has_private_data)]
const SLOTS: &str = include_str!(concat!(env!("OUT_DIR"), "/slot_times.txt"));
#[cfg(not(has_private_data))]
const SLOTS: &str = "";

const SNAPSHOT: &str = "snapshot.enc";
const SESSION: &str = "session.enc";
/// "1" while VTOP waits on an emailed sign-in code.
const OTP_WAIT: &str = "otp-wait";
/// The campus Moodle: its own username and password, session and last list, all encrypted.
const MOODLE_CREDS: &str = "moodle-creds.enc";
const MOODLE_SESSION: &str = "moodle-session.enc";
const MOODLE_LIST: &str = "moodle-list.enc";
const COLD: &str = "cold.enc";
const YOURS: &str = "yours.enc";

struct App {
    vtop: Mutex<Vtop>,
    store: Store,
    snapshot: Mutex<Option<Snapshot>>,
    /// Closing the window leaves larpVIT in the tray.
    background: AtomicBool,
    tray: AtomicBool,
}

type Out<T> = Result<T, String>;

fn err(e: VtopError) -> String {
    e.to_string()
}

async fn keep_session(app: &App, v: &Vtop) {
    if let Some(s) = v.export_session() {
        let _ = app.store.write(SESSION, &s);
        let _ = app.store.write("session-at", &chrono::Utc::now().timestamp().to_string());
    }
}

/// What the window needs when it opens: whether you're signed in, and the last sync.
#[tauri::command]
async fn status(app: State<'_, App>) -> Out<Value> {
    let owner = app.store.owner()?;
    let snapshot = app.snapshot.lock().await.clone();
    if snapshot.is_none() { app.store.read_checked(SNAPSHOT)?; }
    Ok(json!({
        "signedIn": owner.is_some(),
        "canSignIn": MODEL.is_some(),
        "snapshot": snapshot,
        "slots": SLOTS,
        "campus": campus(&app.store.campus()).0,
        "otpWait": app.vtop.lock().await.otp_wait,
        "version": env!("CARGO_PKG_VERSION"),
    }))
}

#[tauri::command]
async fn sign_in(app: State<'_, App>, username: String, password: String, campus_id: Option<String>, captcha: Option<String>) -> Out<()> {
    let mut v = app.vtop.lock().await;
    let picked = point_at(&app, &mut v, campus_id, Some(&username))?;
    v.otp_wait = false;
    app.store.write(OTP_WAIT, "0")?;
    let done = match captcha.as_deref().map(str::trim).filter(|c| !c.is_empty()) {
        Some(typed) if MODEL.is_none() => v.finish_typed_login(&username, &password, typed).await,
        _ => v.login(&username, &password).await,
    };
    if let Err(VtopError::OtpRequired) = done {
        // Held in memory only until the code is in: a closed app starts over.
        v.set_credentials(username.trim().to_string(), password.clone());
        let _ = app.store.write(OTP_WAIT, "1");
    }
    done.map_err(err)?;
    v.set_credentials(username.trim().to_string(), password.clone());
    app.store.save_credentials(username.trim(), &password)?;
    app.store.set_campus(picked);
    keep_session(&app, &v).await;
    Ok(())
}

/// The code VTOP emailed: finishes the sign-in it's waiting on. A first sign-in keeps its
/// username and password only now.
#[tauri::command]
async fn login_code(app: State<'_, App>, code: String) -> Out<()> {
    let mut v = app.vtop.lock().await;
    v.submit_login_otp(&code).await.map_err(err)?;
    let _ = app.store.write(OTP_WAIT, "0");
    if let Some((u, p)) = v.credentials() {
        app.store.save_credentials(&u, &p)?;
        app.store.set_campus(v.campus_id());
    }
    keep_session(&app, &v).await;
    Ok(())
}

/// Another code: VTOP's resend while its sign-in is still open here, else a fresh sign-in
/// (which is what makes VTOP send one). "sent", or "in" when VTOP let you straight in.
#[tauri::command]
async fn login_code_again(app: State<'_, App>) -> Out<String> {
    let mut v = app.vtop.lock().await;
    if v.has_pending_code() {
        v.resend_login_otp().await.map_err(err)?;
        return Ok("sent".into());
    }
    v.otp_wait = false;
    match v.login_saved().await {
        Ok(()) => {
            let _ = app.store.write(OTP_WAIT, "0");
            if let Some((u, p)) = v.credentials() {
                app.store.save_credentials(&u, &p)?;
                app.store.set_campus(v.campus_id());
            }
            keep_session(&app, &v).await;
            Ok("in".into())
        }
        Err(VtopError::OtpRequired) => {
            let _ = app.store.write(OTP_WAIT, "1");
            Ok("sent".into())
        }
        Err(e) => {
            v.otp_wait = true;
            Err(err(e))
        }
    }
}

/// Leaves the code screen of a first sign-in, back to the username and password.
#[tauri::command]
async fn login_code_cancel(app: State<'_, App>) -> Out<()> {
    let mut v = app.vtop.lock().await;
    v.clear();
    v.otp_wait = false;
    let _ = app.store.write(OTP_WAIT, "0");
    Ok(())
}

fn same_owner(old: &str, current: &str, user: Option<&str>, picked: &str) -> bool {
    picked == current && user.is_none_or(|u| old.trim().eq_ignore_ascii_case(u.trim()))
}

#[test]
fn account_changes_require_sign_out() {
    assert!(same_owner("student", "chennai", Some(" STUDENT "), "chennai"));
    assert!(!same_owner("student", "chennai", Some("second"), "chennai"));
    assert!(!same_owner("student", "chennai", None, "vellore"));
}

/// Points the client at the campus picked at sign-in.
fn point_at(app: &App, v: &mut Vtop, campus_id: Option<String>, user: Option<&str>) -> Out<&'static str> {
    let current = campus(&app.store.campus()).0;
    let picked = campus(campus_id.as_deref().unwrap_or(current));
    let owner = app.store.owner()?;
    if let Some(old) = owner {
        if !same_owner(&old, current, user, picked.0) {
            return Err("Sign out before changing account or campus.".into());
        }
    } else if [SNAPSHOT, SESSION, MOODLE_CREDS, MOODLE_LIST, MOODLE_SESSION, COLD, YOURS].iter().any(|key| app.store.read_checked(key).map_or(true, |data| data.is_some())) {
        return Err("Sign out before changing account.".into());
    }
    if picked.0 != v.campus_id() {
        *v = Vtop::new(MODEL.and_then(Solver::parse), picked.1);
    }
    Ok(picked.0)
}

/// Without the captcha weights (a build from source), VTOP's captcha to type: a fresh login
/// form, or with [again] another picture for the same form.
#[tauri::command]
async fn typed_captcha(app: State<'_, App>, campus_id: Option<String>, again: bool) -> Out<String> {
    if MODEL.is_some() {
        return Err("This build solves the captcha itself.".into());
    }
    let mut v = app.vtop.lock().await;
    point_at(&app, &mut v, campus_id, None)?;
    if again { v.another_captcha().await } else { v.begin_typed_login().await }.map_err(err)
}

#[tauri::command]
async fn sign_out(app: State<'_, App>) -> Out<()> {
    let mut v = app.vtop.lock().await;
    v.logout().await;
    *v = Vtop::new(MODEL.and_then(Solver::parse), campus(&app.store.campus()).1);
    app.store.wipe();
    *app.snapshot.lock().await = None;
    Ok(())
}

/// A full read when you ask for it; otherwise what rarely changes is only read every few hours.
#[tauri::command]
async fn sync_now(window: tauri::Window, app: State<'_, App>, everything: bool, choices: Option<Choices>) -> Out<Snapshot> {
    let mut v = app.vtop.lock().await;
    let old = app.snapshot.lock().await.clone();
    let idle = app.store.read("session-at").and_then(|t| t.parse::<i64>().ok()).map(|t| chrono::Utc::now().timestamp() - t).unwrap_or(i64::MAX);
    let progress = |what: &str| {
        let _ = window.emit("sync-progress", what);
    };
    let new = match sync::sync(&mut v, old.as_ref(), everything, idle > 3600, &choices.unwrap_or_default(), &progress).await {
        Ok(n) => n,
        Err(e) => {
            if v.otp_wait {
                let _ = app.store.write(OTP_WAIT, "1");
            }
            return Err(err(e));
        }
    };
    keep_session(&app, &v).await;
    app.store.write(SNAPSHOT, &serde_json::to_string(&new).map_err(|e| e.to_string())?)?;
    *app.snapshot.lock().await = Some(new.clone());
    Ok(new)
}

fn j<T: serde::Serialize>(v: T) -> Value {
    serde_json::to_value(v).unwrap_or(Value::Null)
}

/// A section read when its screen opens, and kept for offline.
#[tauri::command]
async fn section(app: State<'_, App>, name: String, arg: Option<String>, force: Option<bool>) -> Out<Value> {
    let mut v = app.vtop.lock().await;
    let owner = app.store.owner()?.ok_or("Sign in first.")?;
    let section_key = match &arg {
        Some(a) => format!("{name}|{a}"),
        None => name.clone(),
    };
    let key = serde_json::to_string(&(v.campus_id(), &owner, section_key)).map_err(|e| e.to_string())?;
    let mut cold: BTreeMap<String, Value> = app.store.read_checked(COLD)?.and_then(|t| serde_json::from_str(&t).ok()).unwrap_or_default();
    // Only keep entries for this campus and account.
    cold.retain(|k, _| serde_json::from_str::<(String, String, String)>(k)
        .is_ok_and(|(campus, user, _)| campus == v.campus_id() && user == owner));
    let fresh_for = match name.as_str() {
        "rules" | "curriculum" => 14 * 86400,
        "people" | "courses" | "materials" => 86400,
        "circulars" | "projects" | "windows" => 6 * 3600,
        _ => 20 * 60,
    };
    let now = chrono::Utc::now().timestamp();
    if force != Some(true) {
        if let Some(hit) = cold.get(&key) {
            if now - hit["at"].as_i64().unwrap_or(0) < fresh_for {
                return Ok(hit.clone());
            }
        }
    }
    let sem = app.snapshot.lock().await.as_ref().map(|s| s.semester.id.clone()).unwrap_or_default();
    let a = arg.clone().unwrap_or_default();
    let read: Result<Value, VtopError> = async {
        Ok(match name.as_str() {
            "people" => json!({ "proctor": v.proctor().await?, "hodDean": v.hod_dean().await.unwrap_or_default() }),
            "messages" => json!({ "class": v.class_messages().await?, "proctor": v.proctor_messages().await? }),
            "spotlight" => j(v.spotlight().await?),
            "gate" => j(v.gate(a.parse().unwrap_or(7)).await?),
            "money" => json!({ "receipts": v.receipts().await?, "letters": v.fee_letters().await.unwrap_or_default(), "library": tokio::time::timeout(std::time::Duration::from_secs(8), v.library()).await.ok().and_then(|r| r.ok()).unwrap_or_default() }),
            "curriculum" => {
                let (categories, courses) = v.curriculum().await?;
                json!({ "categories": categories, "courses": courses })
            }
            "semesterGrades" => j(v.semester_grades(&a).await?),
            "courses" => j(v.courses().await?),
            "materials" => {
                let c: vtop::models::CourseOption = serde_json::from_str(&a).map_err(|_| VtopError::Blocked)?;
                j(v.materials(&c).await?)
            }
            "clubs" => {
                let (page, general) = v.clubs().await?;
                json!({ "page": page, "general": general })
            }
            "registered" => j(v.registered_next(&sem).await?.map(|(s, t)| json!({ "semester": s, "courses": t }))),
            "signIns" => j(v.sign_ins().await?),
            "allocation" => {
                let (semester, categories) = v.allocation().await?;
                json!({ "semester": semester, "categories": categories })
            }
            "allocationCourses" => j(v.allocation_courses(&a).await?),
            "allocationClasses" => j(v.allocation_classes(&a).await?),
            "sports" => j(v.sports().await?),
            "clubDirectory" => j(v.club_directory().await?),
            "rules" => json!({ "malpractice": v.malpractice().await?, "faqs": v.faqs().await? }),
            "otherExams" => j(v.other_exams(&sem).await?),
            "certificates" => j(v.certificates().await?),
            "mess" => j(v.mess().await?),
            "hostel" => j(v.hostel_requests().await?),
            "activitySemesters" => j(v.activity_semesters().await?),
            "activities" => json!({ "record": v.activities(&a).await?, "qcm": v.qcm(&a).await.unwrap_or_default() }),
            "facultySearch" => j(v.search_faculty(&a).await?),
            "faculty" => j(v.faculty(&a).await?),
            _ => return Err(VtopError::Blocked),
        })
    }
    .await;
    match read {
        Ok(data) => {
            keep_session(&app, &v).await;
            let entry = json!({ "at": now, "data": data });
            cold.insert(key, entry.clone());
            while cold.len() > 128 {
                let oldest = cold.iter().min_by_key(|(_, item)| item["at"].as_i64().unwrap_or_default()).unwrap().0.clone();
                cold.remove(&oldest);
            }
            let _ = app.store.write(COLD, &serde_json::to_string(&cold).unwrap_or_default());
            Ok(entry)
        }
        // Offline or refused: the last copy, if there is one, marked as old.
        Err(e) => match cold.get(&key) {
            Some(hit) if force != Some(true) => Ok(hit.clone()),
            _ => Err(err(e)),
        },
    }
}

/// A form, always fresh from VTOP: nothing here sends anything.
#[tauri::command]
async fn form_read(app: State<'_, App>, name: String, args: Option<BTreeMap<String, String>>) -> Out<Value> {
    let args = args.unwrap_or_default();
    let g = |k: &str| args.get(k).map(|s| s.as_str()).unwrap_or("");
    let mut v = app.vtop.lock().await;
    let read: Result<Value, VtopError> = async {
        Ok(match name.as_str() {
            "leave" => j(v.leave_form().await?),
            "nightSlip" => j(v.night_slip_form().await?),
            "bonafideKinds" => j(v.bonafide_services().await?),
            "bonafide" => j(v.bonafide_form(g("code")).await?),
            "feedback" => {
                let semesters = v.feedback_semesters().await?;
                let Some(sem) = semesters.first().cloned() else { return Err(VtopError::Unexpected("VTOP isn't taking course feedback right now.".into())) };
                json!({ "semester": sem.clone(), "classes": v.class_feedback(&sem.id).await? })
            }
            "paperSeeing" => j(v.paper_seeing_form().await?),
            "paperCourses" => j(v.paper_seeing_courses(g("semester"), g("service"), g("exam")).await?),
            "messComplaint" => j(v.mess_complaint_notes().await?),
            "assignments" => j(v.course_assignments(g("classId")).await?),
            _ => return Err(VtopError::Blocked),
        })
    }
    .await;
    if read.is_ok() {
        keep_session(&app, &v).await;
    }
    read.map(|value| visible_form(&name, value)).map_err(err)
}

// Keep parser data intact for submissions. Only the display model crosses the IPC boundary.
fn visible_form(name: &str, mut value: Value) -> Value {
    if let Some(form) = value.get_mut("form").and_then(Value::as_object_mut) {
        form.remove("hidden");
    }
    if let Some(obj) = value.as_object_mut() {
        obj.remove("hidden");
        if matches!(name, "leave" | "paperCourses") { obj.remove("fields"); }
    }
    value
}

#[test]
fn only_visible_form_controls_cross_ipc() {
    let page = json!({"form":{"fields":[{"name":"course"}],"hidden":[["_csrf","private"]]}});
    assert_eq!(visible_form("nightSlip", page), json!({"form":{"fields":[{"name":"course"}]}}));
    for name in ["leave", "paperCourses"] {
        assert_eq!(visible_form(name, json!({"fields":[["id","private"]]})), json!({}));
    }
}

#[derive(serde::Deserialize)]
struct PickedFile {
    name: String,
    mime: String,
    data: String,
}

fn decoded(file: &PickedFile) -> Out<Vec<u8>> {
    base64::engine::general_purpose::STANDARD.decode(&file.data).map_err(|_| "Couldn't read that file.".to_string())
}

/// The only way anything changes on VTOP. The window calls it from a confirm button, once you've
/// seen everything that goes; a sync can't reach it. Money, passwords and registration aren't here.
#[tauri::command]
async fn vtop_send(app: State<'_, App>, action: String, args: Option<Value>, file: Option<PickedFile>) -> Out<Value> {
    let args = args.unwrap_or(Value::Null);
    let g = |k: &str| args[k].as_str().unwrap_or("").to_string();
    let values: BTreeMap<String, String> = serde_json::from_value(args["values"].clone()).unwrap_or_default();
    let consent = Consent::given(&action);
    let mut v = app.vtop.lock().await;
    if !v.has_session() {
        v.login_saved().await.map_err(err)?;
    }
    let sent: Result<Value, VtopError> = async {
        Ok(match action.as_str() {
            "leave" => {
                let pairs: Vec<(String, String)> = ["leaveCode", "visitingPlace", "leaveFromDate", "fromTime", "leaveToDate", "toTime", "reason"].iter().map(|k| (k.to_string(), values.get(*k).cloned().unwrap_or_default())).collect();
                j(v.apply_leave(&consent, &pairs).await?)
            }
            "nightSlip" => j(v.apply_night_slip(&consent, &values).await?),
            "event" => j(v.register_event(&consent, &g("eventId")).await?),
            "feedback" => j(v.submit_class_feedback(&consent, &g("semester"), &g("classId"), &g("text")).await?),
            "paperSeeing" => {
                let chosen: Vec<String> = serde_json::from_value(args["chosen"].clone()).unwrap_or_default();
                j(v.submit_paper_seeing(&consent, &g("semester"), &g("service"), &g("exam"), &chosen).await?)
            }
            "bonafide" => j(v.apply_bonafide(&consent, &g("code"), &values).await?),
            "messComplaint" => {
                let f = file.as_ref().ok_or_else(|| VtopError::Unexpected("Add a photo or PDF first.".into()))?;
                let bytes = decoded(f).map_err(VtopError::Unexpected)?;
                j(v.send_mess_complaint(&consent, &g("text"), &f.name, &f.mime, bytes).await?)
            }
            "upload" => {
                let f = file.as_ref().ok_or_else(|| VtopError::Unexpected("Choose a file first.".into()))?;
                if f.data.len() > 6 * 1024 * 1024 {
                    return Err(VtopError::Unexpected("VTOP takes up to 4 MB.".into()));
                }
                let bytes = decoded(f).map_err(VtopError::Unexpected)?;
                let sem = g("semester");
                let form = v.open_upload(&consent, if sem.is_empty() { None } else { Some(&sem) }, &g("classId"), &g("code")).await?;
                let outcome = v.upload(&consent, &form, &f.name, &f.mime, bytes).await?;
                j(outcome)
            }
            "uploadOtp" => {
                j(v.submit_upload_otp(&consent, &g("classId"), &g("otp"), &g("code")).await?)
            }
            "uploadCancel" => {
                v.cancel_upload(&g("classId")).await;
                Value::Null
            }
            _ => return Err(VtopError::Blocked),
        })
    }
    .await;
    keep_session(&app, &v).await;
    sent.map_err(|e| match e {
        VtopError::SessionExpired => "VTOP ended the session, so that wasn't sent. Nothing changed. Try again.".to_string(),
        other => err(other),
    })
}

/// Your reminders, corrections, friends and plans, encrypted with the rest.
#[tauri::command]
async fn yours_load(app: State<'_, App>) -> Out<Option<String>> {
    app.store.read_checked(YOURS)
}

#[tauri::command]
async fn yours_save(app: State<'_, App>, text: String) -> Out<()> {
    if text.len() > 16 * 1024 * 1024 { return Err("Local data too large.".into()); }
    let _session = app.vtop.lock().await;
    if app.store.owner()?.is_none() { return Err("Sign in first.".into()); }
    app.store.write(YOURS, &text)
}

#[tauri::command]
fn notify(handle: tauri::AppHandle, title: String, body: String) -> Out<()> {
    handle.notification().builder().title(title).body(body).show().map_err(|e| e.to_string())
}

fn file_rows(dir: &std::path::Path, nested: bool, saved: bool, out: &mut Vec<Value>) {
    let Ok(read) = std::fs::read_dir(dir) else { return };
    for e in read.flatten() {
        let p = e.path();
        if p.is_dir() {
            if nested {
                file_rows(&p, false, saved, out);
            }
            continue;
        }
        let name = p.file_name().map(|n| n.to_string_lossy().to_string()).unwrap_or_default();
        if name == ".part" {
            continue;
        }
        let key = if nested { String::new() } else { p.parent().and_then(|d| d.file_name()).map(|n| n.to_string_lossy().to_string()).unwrap_or_default() };
        let size = e.metadata().map(|m| m.len()).unwrap_or(0);
        out.push(json!({ "name": name, "path": p.to_string_lossy(), "size": size, "saved": saved, "key": key, "pdf": name.to_lowercase().ends_with(".pdf") }));
    }
}

/// What larpVIT keeps: copies you saved in Downloads/larpVIT, and files you've opened, which read offline.
#[tauri::command]
async fn files_list(app: State<'_, App>) -> Out<Value> {
    let mut saved = vec![];
    if let Some(d) = downloads() {
        file_rows(&d, false, true, &mut saved);
    }
    let mut cached = vec![];
    file_rows(app.store.previews(), true, false, &mut cached);
    Ok(json!({ "saved": saved, "cached": cached, "folder": downloads().map(|d| d.to_string_lossy().to_string()) }))
}

fn ours(app: &App, path: &str) -> Out<PathBuf> {
    let p = PathBuf::from(path).canonicalize().map_err(|_| "That file is gone.".to_string())?;
    let ok = [Some(app.store.previews().clone()), downloads()].into_iter().flatten().filter_map(|d| d.canonicalize().ok()).any(|d| p.starts_with(d));
    if ok {
        Ok(p)
    } else {
        Err("larpVIT only touches files it fetched.".into())
    }
}

#[tauri::command]
async fn file_delete(app: State<'_, App>, path: String) -> Out<()> {
    let p = ours(&app, &path)?;
    std::fs::remove_file(&p).map_err(|e| e.to_string())?;
    if let Some(parent) = p.parent().filter(|d| d.starts_with(app.store.previews().canonicalize().unwrap_or_default())) {
        if parent != app.store.previews().canonicalize().unwrap_or_default() {
            std::fs::remove_dir(parent).ok();
        }
    }
    Ok(())
}

/// Publish only complete files. Preserve earlier downloads with the same name.
fn save_download(dir: &std::path::Path, name: &str, mut input: impl std::io::Read) -> Out<PathBuf> {
    let name = safe_name(name);
    let original = std::path::Path::new(&name);
    let stem = original.file_stem().and_then(|s| s.to_str()).unwrap_or("file");
    let ext = original.extension().and_then(|s| s.to_str()).map(|s| format!(".{s}")).unwrap_or_default();
    let mut tmp = tempfile::NamedTempFile::new_in(dir).map_err(|e| e.to_string())?;
    std::io::copy(&mut input, &mut tmp).map_err(|e| e.to_string())?;
    for n in 0..10000 {
        let dest = if n == 0 { dir.join(&name) } else { dir.join(format!("{stem} ({n}){ext}")) };
        match tmp.persist_noclobber(&dest) {
            Ok(_) => return Ok(dest),
            Err(e) if e.error.kind() == std::io::ErrorKind::AlreadyExists => tmp = e.file,
            Err(e) => return Err(e.to_string()),
        }
    }
    Err("Choose a different file name.".into())
}

#[test]
fn repeated_download_preserves_both_files() {
    let root = tempfile::tempdir().unwrap();
    let one = save_download(root.path(), "report.pdf", &b"old"[..]).unwrap();
    let two = save_download(root.path(), "report.pdf", &b"new"[..]).unwrap();
    assert_eq!(std::fs::read(one).unwrap(), b"old");
    assert_eq!(std::fs::read(two).unwrap(), b"new");
}

/// A file made here (a scan as a PDF, the classes as .ics) into Downloads/larpVIT.
#[tauri::command]
async fn save_made(name: String, text: Option<String>, data: Option<String>) -> Out<Value> {
    if text.as_ref().or(data.as_ref()).is_some_and(|s| s.len() > 128 * 1024 * 1024) { return Err("File too large.".into()); }
    let dir = downloads().ok_or("No Downloads folder on this computer.")?;
    std::fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
    let bytes = match (text, data) {
        (Some(t), _) => t.into_bytes(),
        (_, Some(d)) => base64::engine::general_purpose::STANDARD.decode(d).map_err(|_| "Couldn't read that.".to_string())?,
        _ => return Err("Nothing to save.".into()),
    };
    let path = save_download(&dir, &name, &bytes[..])?;
    Ok(json!({ "path": path.to_string_lossy(), "name": path.file_name().and_then(|s| s.to_str()), "pdf": name.to_lowercase().ends_with(".pdf") }))
}

/// A week as a QR code's squares, row by row.
#[tauri::command]
fn qr_encode(text: String) -> Out<Value> {
    let code = qrcode::QrCode::with_error_correction_level(text.as_bytes(), qrcode::EcLevel::M).map_err(|_| "That's too long for one QR code.".to_string())?;
    let size = code.width();
    let dark: Vec<bool> = code.to_colors().into_iter().map(|c| c == qrcode::Color::Dark).collect();
    Ok(json!({ "size": size, "dark": dark }))
}

/// Whatever QR code is in this picture.
#[tauri::command]
fn qr_decode(data: String) -> Out<Option<String>> {
    if data.len() > 16 * 1024 * 1024 { return Err("Picture too large.".into()); }
    let bytes = base64::engine::general_purpose::STANDARD.decode(data).map_err(|_| "Couldn't read that picture.".to_string())?;
    let mut reader = image::ImageReader::new(std::io::Cursor::new(bytes)).with_guessed_format().map_err(|e| e.to_string())?;
    let mut limits = image::Limits::default();
    limits.max_image_width = Some(6000);
    limits.max_image_height = Some(6000);
    limits.max_alloc = Some(96 * 1024 * 1024);
    reader.limits(limits);
    let img = reader.decode().map_err(|_| "Couldn't read that picture.".to_string())?.to_luma8();
    let mut prepared = rqrr::PreparedImage::prepare(img);
    Ok(prepared.detect_grids().into_iter().find_map(|g| g.decode().ok().map(|(_, text)| text)))
}

#[tauri::command]
fn set_background(app: State<'_, App>, on: bool) -> bool {
    app.background.store(on, Ordering::Relaxed);
    app.tray.load(Ordering::Relaxed)
}

#[cfg(desktop)]
#[tauri::command]
fn set_autostart(handle: tauri::AppHandle, on: bool) -> Out<bool> {
    let auto = handle.autolaunch();
    if on { auto.enable() } else { auto.disable() }.map_err(|e| e.to_string())?;
    auto.is_enabled().map_err(|e| e.to_string())
}

/// A phone opens apps itself: nothing starts at login there.
#[cfg(mobile)]
#[tauri::command]
fn set_autostart(_on: bool) -> Out<bool> {
    Ok(false)
}

#[cfg(desktop)]
#[tauri::command]
fn autostart_on(handle: tauri::AppHandle) -> bool {
    handle.autolaunch().is_enabled().unwrap_or(false)
}

#[cfg(mobile)]
#[tauri::command]
fn autostart_on() -> bool {
    false
}

/// The next class, on the tray icon: what a home screen widget says on the phone.
#[tauri::command]
fn tray_text(handle: tauri::AppHandle, text: String) {
    #[cfg(desktop)]
    if let Some(tray) = handle.tray_by_id("main") {
        let _ = tray.set_tooltip(Some(text));
    }
    #[cfg(mobile)]
    let _ = (handle, text);
}

/// Keeps the last raw page of each kind, for fixing a parser. Off unless you turn it on.
#[tauri::command]
async fn save_pages(app: State<'_, App>, on: bool) -> Out<()> {
    let dir = if on { downloads().map(|d| d.join("vtop-pages")) } else { None };
    app.vtop.lock().await.set_page_folder(dir);
    Ok(())
}

#[cfg(desktop)]
fn show_main(handle: &tauri::AppHandle) {
    if let Some(w) = handle.get_webview_window("main") {
        let _ = w.show();
        let _ = w.unminimize();
        let _ = w.set_focus();
    }
}

#[cfg(desktop)]
fn make_tray(handle: &tauri::AppHandle) -> tauri::Result<()> {
    let open = MenuItem::with_id(handle, "open", "Open larpVIT", true, None::<&str>)?;
    let sync = MenuItem::with_id(handle, "sync", "Sync now", true, None::<&str>)?;
    let quit = MenuItem::with_id(handle, "quit", "Quit", true, None::<&str>)?;
    let menu = Menu::with_items(handle, &[&open, &sync, &quit])?;
    let mut tray = TrayIconBuilder::with_id("main").menu(&menu).tooltip("larpVIT").show_menu_on_left_click(false);
    if let Some(icon) = handle.default_window_icon() {
        tray = tray.icon(icon.clone());
    }
    tray.on_menu_event(|h, e| match e.id.as_ref() {
        "open" => show_main(h),
        "sync" => {
            let _ = h.emit("tray-sync", ());
        }
        "quit" => h.exit(0),
        _ => {}
    })
    .on_tray_icon_event(|t, e| {
        if let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } = e {
            show_main(t.app_handle());
        }
    })
    .build(handle)?;
    Ok(())
}

/// Folder name for a preview: the SHA-256 of its key, hex encoded.
/// Keys that differ only in punctuation, or collide under a weaker
/// hash, still get different folders, and the name stays short.
fn preview_folder_name(key: &str) -> String {
    use sha2::{Digest, Sha256};
    format!("{:x}", Sha256::digest(key.as_bytes()))
}

/// True for a folder named by [preview_folder_name]: 64 lowercase
/// hex digits. Anything else predates the hashed naming.
fn is_preview_folder_name(name: &str) -> bool {
    name.len() == 64
        && name
            .bytes()
            .all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
}

/// Clear preview folders named before the SHA-256 naming. Nothing
/// looks them up now, so they would only sit there until the size
/// trim reached them; saved files live elsewhere and are untouched.
fn sweep_old_previews(root: &std::path::Path) {
    let Ok(entries) = std::fs::read_dir(root) else { return };
    for entry in entries.flatten() {
        let path = entry.path();
        let hashed = path
            .file_name()
            .and_then(|n| n.to_str())
            .is_some_and(is_preview_folder_name);
        if path.is_dir() && !hashed {
            let _ = std::fs::remove_dir_all(&path);
        }
    }
}

fn trim_previews(root: &std::path::Path, active: &std::path::Path) {
    let mut files = Vec::new();
    let mut bytes = 0u64;
    for dir in std::fs::read_dir(root).into_iter().flatten().flatten() {
        if !dir.file_type().is_ok_and(|t| t.is_dir()) { continue; }
        for file in std::fs::read_dir(dir.path()).into_iter().flatten().flatten() {
            let Ok(meta) = file.metadata() else { continue };
            bytes += meta.len();
            if dir.path() != active { files.push((meta.modified().ok(), meta.len(), file.path())); }
        }
    }
    files.sort_by_key(|item| item.0);
    for (_, len, path) in files {
        if bytes <= 512 * 1024 * 1024 { break; }
        if std::fs::remove_file(&path).is_ok() {
            bytes -= len;
            if let Some(dir) = path.parent() { std::fs::remove_dir(dir).ok(); }
        }
    }
}

fn safe_name(name: &str) -> String {
    let n: String = name.chars().map(|c| if "<>:\"/\\|?*".contains(c) || c.is_control() { '_' } else { c }).collect();
    let n = n.trim().trim_matches('.').to_string();
    let base = n.split('.').next().unwrap_or("").trim().to_ascii_uppercase();
    if matches!(base.as_str(), "CON" | "PRN" | "AUX" | "NUL") ||
        (base.len() == 4 && (base.starts_with("COM") || base.starts_with("LPT")) && base.ends_with(|c: char| c.is_ascii_digit())) {
        return format!("_{n}");
    }
    if n.is_empty() {
        "file".to_string()
    } else {
        n
    }
}

#[cfg(desktop)]
fn downloads() -> Option<PathBuf> {
    dirs::download_dir().map(|d| d.join("larpVIT"))
}

/// On a phone, the app's own Documents folder, which the Files app shows.
#[cfg(mobile)]
fn downloads() -> Option<PathBuf> {
    std::env::var_os("HOME").map(|h| PathBuf::from(h).join("Documents").join("larpVIT"))
}

/// The complete file in a preview folder. An interrupted download or an empty file doesn't count
/// and is cleared, so the next try fetches it again.
fn finished_file(folder: &std::path::Path) -> Option<PathBuf> {
    let mut found = None;
    for path in std::fs::read_dir(folder).ok()?.flatten().map(|e| e.path()).filter(|p| p.is_file()) {
        let broken = path.file_name().is_some_and(|n| n == ".part") || path.metadata().map(|m| m.len() == 0).unwrap_or(true);
        if broken {
            std::fs::remove_file(&path).ok();
        } else if found.is_none() {
            found = Some(path);
        }
    }
    found
}

/// Fetches a file VTOP serves into the preview cache, ready to read here. [save] also keeps a
/// copy in Downloads/larpVIT.
#[tauri::command]
async fn fetch_file(app: State<'_, App>, kind: String, args: BTreeMap<String, String>, key: String, save: bool) -> Out<Value> {
    let mut v = app.vtop.lock().await;
    let folder = app.store.previews().join(preview_folder_name(&key));
    let path = match finished_file(&folder) {
        Some(p) => p,
        None => {
            std::fs::create_dir_all(&folder).map_err(|e| e.to_string())?;
            let tmp = folder.join(".part");
            let fetched = v.fetch_file(&kind, &args, &tmp).await;
            if fetched.is_err() {
                std::fs::remove_file(&tmp).ok();
            }
            let (name, kind_of) = fetched.map_err(err)?;
            keep_session(&app, &v).await;
            let mut name = safe_name(&name.unwrap_or_else(|| key.clone()));
            if kind_of == "application/pdf" && !name.to_lowercase().ends_with(".pdf") {
                name.push_str(".pdf");
            }
            let target = folder.join(name);
            std::fs::rename(&tmp, &target).map_err(|e| e.to_string())?;
            target
        }
    };
    trim_previews(app.store.previews(), &folder);
    let name = path.file_name().map(|n| n.to_string_lossy().to_string()).unwrap_or_default();
    let mut saved = Value::Null;
    if save {
        let dir = downloads().ok_or("No Downloads folder on this computer.")?;
        std::fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
        let copy = save_download(&dir, &name, std::fs::File::open(&path).map_err(|e| e.to_string())?)?;
        saved = json!(copy.to_string_lossy());
    }
    Ok(json!({ "path": path.to_string_lossy(), "name": name, "pdf": name.to_lowercase().ends_with(".pdf"), "saved": saved }))
}

/// Opens a file larpVIT fetched in whatever opens its type. Only ever one of ours.
#[tauri::command]
async fn open_file(app: State<'_, App>, path: String) -> Out<()> {
    let p = ours(&app, &path)?;
    open::that_detached(p).map_err(|_| "Nothing on this computer opens that file.".to_string())
}

#[tauri::command]
fn open_link(url: String) -> Out<()> {
    // A phone number to dial (the emergency numbers, on a phone): digits only.
    let dial = url.strip_prefix("tel:").map(|n| !n.is_empty() && n.chars().all(|c| c.is_ascii_digit())).unwrap_or(false);
    let mail = url.strip_prefix("mailto:").is_some_and(|s| {
        s.split_once('@').is_some_and(|(user, domain)| !user.is_empty() && !domain.is_empty() && !domain.contains('@'))
            && s.bytes().all(|b| b.is_ascii_alphanumeric() || b".+-_@".contains(&b))
    });
    if !url.starts_with("https://") && !url.starts_with("http://") && !mail && !dial {
        return Err("That isn't a web link.".into());
    }
    open::that_detached(url).map_err(|e| e.to_string())
}

/// The newest release on GitHub, for "a new version is out". Sends nothing about you.
#[tauri::command]
async fn latest_version() -> Out<Option<String>> {
    let client = reqwest::Client::builder().user_agent("larpVIT").timeout(std::time::Duration::from_secs(30)).build().map_err(|e| e.to_string())?;
    let resp = client.get("https://api.github.com/repos/larpvit/larpvit-app/releases/latest").send().await.map_err(|e| e.to_string())?;
    let v: Value = serde_json::from_str(&vtop::client::limited_text(resp).await.map_err(err)?).map_err(|e| e.to_string())?;
    Ok(v["tag_name"].as_str().map(|t| t.trim_start_matches('v').to_string()))
}

/// The newest release with what's new in it: its "- " lines, without their markdown.
#[tauri::command]
async fn latest_release() -> Out<Option<Value>> {
    let client = reqwest::Client::builder().user_agent("larpVIT").timeout(std::time::Duration::from_secs(30)).build().map_err(|e| e.to_string())?;
    let resp = client.get("https://api.github.com/repos/larpvit/larpvit-app/releases/latest").send().await.map_err(|e| e.to_string())?;
    let v: Value = serde_json::from_str(&vtop::client::limited_text(resp).await.map_err(err)?).map_err(|e| e.to_string())?;
    let notes: Vec<String> = v["body"]
        .as_str()
        .unwrap_or("")
        .lines()
        .map(str::trim)
        .filter_map(|l| l.strip_prefix("- "))
        .map(|l| l.replace("**", "").replace('`', "").trim().to_string())
        .filter(|l| !l.is_empty())
        .collect();
    Ok(v["tag_name"].as_str().map(|t| json!({ "version": t.trim_start_matches('v'), "notes": notes, "url": v["html_url"] })))
}

/// One page of your campus library's catalogue search, as HTML for the window to read. Only
/// the words typed are sent, and only to the catalogue of the campus you picked.
#[tauri::command]
async fn library_page(app: State<'_, App>, query: String, offset: u32) -> Out<Value> {
    let Some(base) = campus(&app.store.campus()).2 else { return Err("No catalogue to search.".into()) };
    let http = http_builder().connect_timeout(std::time::Duration::from_secs(15)).timeout(std::time::Duration::from_secs(30)).build().map_err(|e| e.to_string())?;
    let res = http
        .get(format!("{base}/cgi-bin/koha/opac-search.pl"))
        .query(&[("idx", "kw"), ("q", query.trim()), ("offset", &offset.to_string()), ("count", "20")])
        .send()
        .await
        .map_err(|_| "The library didn't answer. Check your connection and try again.".to_string())?;
    let url = res.url().to_string();
    let html = vtop::client::limited_text(res).await.map_err(|e| e.to_string())?;
    Ok(json!({ "html": html, "url": url, "base": base }))
}

// ---- Moodle ------------------------------------------------------------------------------

/// Signed in or not, the last list read and when. `available` is false where larpVIT knows no Moodle.
fn moodle_state(app: &App) -> Value {
    let base = moodle::base_for(&app.store.campus());
    let saved: Value = app.store.read(MOODLE_LIST).and_then(|t| serde_json::from_str(&t).ok()).unwrap_or(json!({ "list": [], "at": 0 }));
    json!({ "available": base.is_some(), "host": base.map(|b| b.trim_start_matches("https://")), "signedIn": app.store.read(MOODLE_CREDS).is_some(), "list": saved["list"], "at": saved["at"] })
}

/// Due from a week ago (overdue, still open) to two months on; signs in again once if Moodle dropped the session.
async fn moodle_read(app: &App) -> Out<()> {
    let base = moodle::base_for(&app.store.campus()).ok_or("larpVIT doesn't know your campus's Moodle.")?;
    let creds: Value = app.store.read(MOODLE_CREDS).and_then(|t| serde_json::from_str(&t).ok()).ok_or("Sign in to Moodle first.")?;
    let (user, pass) = (creds["u"].as_str().unwrap_or_default(), creds["p"].as_str().unwrap_or_default());
    let mut m = moodle::Moodle::new(base);
    if let Some(s) = app.store.read(MOODLE_SESSION) {
        m.restore_session(&s);
    }
    let now = chrono::Utc::now().timestamp();
    let (from, to) = (now - 7 * 86_400, now + 60 * 86_400);
    let list = match if m.sesskey.is_some() { m.deadlines(from, to).await } else { Err(moodle::MoodleError::SignedOut) } {
        Err(moodle::MoodleError::SignedOut) => {
            m.login(user, pass).await.map_err(|e| match e {
                moodle::MoodleError::Login(_) => "Moodle no longer takes your saved password. Sign out of Moodle here and in again.".to_string(),
                e => e.to_string(),
            })?;
            m.deadlines(from, to).await.map_err(|e| e.to_string())?
        }
        r => r.map_err(|e| e.to_string())?,
    };
    if let Some(s) = m.export_session() {
        let _ = app.store.write(MOODLE_SESSION, &s);
    }
    app.store.write(MOODLE_LIST, &json!({ "list": list, "at": now * 1000 }).to_string())
}

#[tauri::command]
async fn moodle_status(app: State<'_, App>) -> Out<Value> {
    Ok(moodle_state(&app))
}

/// Signs in to the campus Moodle (only its sign-in form) and reads what's due.
#[tauri::command]
async fn moodle_sign_in(app: State<'_, App>, username: String, password: String) -> Out<Value> {
    let base = moodle::base_for(&app.store.campus()).ok_or("larpVIT doesn't know your campus's Moodle.")?;
    let mut m = moodle::Moodle::new(base);
    m.login(&username, &password).await.map_err(|e| e.to_string())?;
    if let Some(s) = m.export_session() {
        let _ = app.store.write(MOODLE_SESSION, &s);
    }
    app.store.write(MOODLE_CREDS, &json!({ "u": username.trim(), "p": password }).to_string())?;
    moodle_read(&app).await?;
    Ok(moodle_state(&app))
}

#[tauri::command]
async fn moodle_refresh(app: State<'_, App>) -> Out<Value> {
    moodle_read(&app).await?;
    Ok(moodle_state(&app))
}

/// Forgets the Moodle username, password, session and list.
#[tauri::command]
async fn moodle_sign_out(app: State<'_, App>) -> Out<Value> {
    for f in [MOODLE_CREDS, MOODLE_SESSION, MOODLE_LIST] {
        app.store.remove(f);
    }
    Ok(moodle_state(&app))
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    #[cfg(desktop)]
    let context = tauri::generate_context!();
    #[cfg(desktop)]
    if context.config().identifier == "me.larpvit.campuspreview" {
        tauri::Builder::default()
            .invoke_handler(tauri::generate_handler![open_link])
            .run(context)
            .expect("Campus preview");
        return;
    }
    #[cfg(not(desktop))]
    let context = tauri::generate_context!();
    let builder = tauri::Builder::default().plugin(tauri_plugin_notification::init());
    #[cfg(desktop)]
    let builder = builder
        // Opening larpVIT again brings back the one already in the tray.
        .plugin(tauri_plugin_single_instance::init(|h, _, _| show_main(h)))
        .plugin(tauri_plugin_autostart::init(MacosLauncher::LaunchAgent, Some(vec!["--hidden"])))
        .plugin(tauri_plugin_updater::Builder::new().build())
        .plugin(tauri_plugin_process::init());
    builder
        .setup(|tauri_app| {
            let dir = tauri_app.path().app_data_dir()?;
            let cache = tauri_app.path().app_cache_dir()?;
            let store = Store::new(dir, cache);
            sweep_old_previews(store.previews());
            let mut v = Vtop::new(MODEL.and_then(Solver::parse), campus(&store.campus()).1);
            v.otp_wait = store.read(OTP_WAIT).as_deref() == Some("1");
            if let Some((u, p)) = store.credentials() {
                v.set_credentials(u, p);
                if let Some(s) = store.read(SESSION) {
                    v.restore_session(&s);
                }
            }
            let snapshot = store.read(SNAPSHOT).and_then(|t| serde_json::from_str(&t).ok());
            tauri_app.manage(App { vtop: Mutex::new(v), store, snapshot: Mutex::new(snapshot), background: AtomicBool::new(false), tray: AtomicBool::new(false) });
            // Some Linux desktops have no tray; then closing the window quits, as you'd expect.
            #[cfg(desktop)]
            {
                let tray = make_tray(tauri_app.handle()).is_ok();
                tauri_app.state::<App>().tray.store(tray, Ordering::Relaxed);
                if !std::env::args().any(|a| a == "--hidden") {
                    show_main(tauri_app.handle());
                }
            }
            Ok(())
        })
        .on_window_event(|window, event| {
            if let tauri::WindowEvent::CloseRequested { api, .. } = event {
                let app = window.state::<App>();
                if app.background.load(Ordering::Relaxed) && app.tray.load(Ordering::Relaxed) {
                    api.prevent_close();
                    let _ = window.hide();
                }
            }
        })
        .invoke_handler(tauri::generate_handler![
            status, sign_in, typed_captcha, login_code, login_code_again, login_code_cancel, moodle_status, moodle_sign_in, moodle_refresh, moodle_sign_out, sign_out, sync_now, section, form_read, vtop_send, yours_load, yours_save, notify, files_list, file_delete, save_made, qr_encode, qr_decode,
            set_background, set_autostart, autostart_on, tray_text, save_pages, fetch_file, open_file, open_link, latest_version, latest_release, library_page
        ])
        .run(context)
        .expect("larpVIT");
}

#[cfg(test)]
mod tests {
    use super::finished_file;
    use super::{is_preview_folder_name, preview_folder_name, sweep_old_previews};

    #[test]
    fn only_a_complete_file_counts_as_fetched() {
        let dir = std::env::temp_dir().join(format!("larpvit-finished-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        std::fs::write(dir.join(".part"), b"half").unwrap();
        std::fs::write(dir.join("empty.pdf"), b"").unwrap();
        assert_eq!(finished_file(&dir), None);
        assert!(std::fs::read_dir(&dir).unwrap().next().is_none(), "broken files are cleared");

        std::fs::write(dir.join("notes.pdf"), b"PDFDATA").unwrap();
        assert_eq!(finished_file(&dir), Some(dir.join("notes.pdf")));
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn preview_folder_names_are_hashed() {
        // Punctuation-only differences and hashCode-style collisions
        // ("Aa"/"BB") must not share a folder.
        assert_ne!(preview_folder_name("a/b"), preview_folder_name("a:b"));
        assert_ne!(preview_folder_name("Aa"), preview_folder_name("BB"));
        assert_eq!(preview_folder_name("CSE101"), preview_folder_name("CSE101"));
        assert_eq!(preview_folder_name(&"x".repeat(500)).len(), 64);
        assert!(is_preview_folder_name(&preview_folder_name("CSE101")));
        assert!(!is_preview_folder_name("CSE101"));
        assert!(!is_preview_folder_name(&"A".repeat(64)));
        assert!(!is_preview_folder_name(&"a".repeat(63)));
        assert!(!is_preview_folder_name(""));
    }

    #[test]
    fn sweep_clears_only_old_preview_folders() {
        let root = std::env::temp_dir()
            .join(format!("larpvit-sweep-test-{}", std::process::id()));
        let hashed = root.join(preview_folder_name("CSE101"));
        let old = root.join("CSE101");
        let _ = std::fs::remove_dir_all(&root);
        std::fs::create_dir_all(&hashed).unwrap();
        std::fs::create_dir_all(&old).unwrap();
        std::fs::write(hashed.join("notes.pdf"), b"hashed").unwrap();
        std::fs::write(old.join("notes.pdf"), b"old").unwrap();
        std::fs::write(root.join("loose.txt"), b"loose").unwrap();

        sweep_old_previews(&root);

        assert!(hashed.join("notes.pdf").exists());
        assert!(!old.exists());
        assert!(root.join("loose.txt").exists());
        let _ = std::fs::remove_dir_all(&root);
    }
}

#[test]
fn private_upload_fields_stay_in_the_client() {
    let result = vtop::forms::UploadOutcome::NeedsOtp {
        email: "sample".into(), fields: vec![("name".into(), "private".into())],
        otp_field: "code".into(), error: None,
    };
    assert_eq!(json!(result), json!({"kind":"NeedsOtp", "email":"sample", "error":null}));
    assert_eq!(safe_name("CON.pdf"), "_CON.pdf");
}
