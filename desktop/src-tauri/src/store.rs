//! What stays on this computer: your password in the system's keychain, and everything else
//! in files encrypted with a key kept there too. Signing out erases all of it.

use aes_gcm::aead::{Aead, KeyInit};
use aes_gcm::{Aes256Gcm, Key, Nonce};
use base64::Engine;
use rand::RngCore;
use std::path::PathBuf;

const SERVICE: &str = "larpVIT";
const B64: base64::engine::GeneralPurpose = base64::engine::general_purpose::STANDARD;

pub struct Store {
    dir: PathBuf,
    previews: PathBuf,
}

fn entry(name: &str) -> Result<keyring::Entry, String> {
    keyring::Entry::new(SERVICE, name).map_err(|_| "This computer's keychain isn't available.".to_string())
}

impl Store {
    pub fn new(dir: PathBuf, cache: PathBuf) -> Store {
        std::fs::create_dir_all(&dir).ok();
        let previews = cache.join("previews");
        std::fs::create_dir_all(&previews).ok();
        Store { dir, previews }
    }

    pub fn previews(&self) -> &PathBuf {
        &self.previews
    }

    fn key(&self, create: bool) -> Result<Vec<u8>, String> {
        static LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());
        let _guard = LOCK.lock().map_err(|_| "Keychain unavailable.")?;
        let e = entry("vault-key")?;
        if let Some(bytes) = existing_key(e.get_password())? { return Ok(bytes); }
        if !create || self.has_vault()? { return Err("Vault key missing. Unlock your keychain and retry.".into()); }
        let mut k = vec![0u8; 32];
        rand::thread_rng().fill_bytes(&mut k);
        e.set_password(&B64.encode(&k)).map_err(|_| "Couldn't save to this computer's keychain.".to_string())?;
        Ok(k)
    }

    /// Writes [name], encrypted. Replaced in one step, so a crash can't leave half a file.
    pub fn write(&self, name: &str, text: &str) -> Result<(), String> {
        static WRITES: std::sync::Mutex<()> = std::sync::Mutex::new(());
        let _guard = WRITES.lock().map_err(|_| "Storage unavailable.")?;
        let key = self.key(true)?;
        let cipher = Aes256Gcm::new(Key::<Aes256Gcm>::from_slice(&key));
        let mut nonce = [0u8; 12];
        rand::thread_rng().fill_bytes(&mut nonce);
        let sealed = cipher.encrypt(Nonce::from_slice(&nonce), text.as_bytes()).map_err(|_| "Couldn't encrypt.".to_string())?;
        let mut out = nonce.to_vec();
        out.extend(sealed);
        use std::io::Write;
        let mut tmp = tempfile::NamedTempFile::new_in(&self.dir).map_err(|e| e.to_string())?;
        tmp.write_all(&out).and_then(|_| tmp.as_file().sync_all()).map_err(|e| e.to_string())?;
        tmp.persist(self.dir.join(name)).map(|_| ()).map_err(|e| e.to_string())
    }

    pub fn read_checked(&self, name: &str) -> Result<Option<String>, String> {
        if !self.dir.join(name).try_exists().map_err(|e| e.to_string())? { return Ok(None); }
        self.read(name).map(Some).ok_or("Could not open encrypted data. Unlock the keychain and restart larpVIT.".into())
    }

    pub fn read(&self, name: &str) -> Option<String> {
        let bytes = std::fs::read(self.dir.join(name)).ok()?;
        if bytes.len() < 13 {
            return None;
        }
        let key = self.key(false).ok()?;
        let cipher = Aes256Gcm::new(Key::<Aes256Gcm>::from_slice(&key));
        let plain = cipher.decrypt(Nonce::from_slice(&bytes[..12]), &bytes[12..]).ok()?;
        String::from_utf8(plain).ok()
    }

    pub fn save_credentials(&self, username: &str, password: &str) -> Result<(), String> {
        entry("credentials")?
            .set_password(&serde_json::json!({ "u": username, "p": password }).to_string())
            .map_err(|_| "Couldn't save to this computer's keychain.".to_string())
    }

    pub fn has_vault(&self) -> Result<bool, String> {
        for item in std::fs::read_dir(&self.dir).map_err(|e| e.to_string())? {
            if item.map_err(|e| e.to_string())?.path().extension().is_some_and(|s| s == "enc") { return Ok(true); }
        }
        Ok(false)
    }

    pub fn owner(&self) -> Result<Option<String>, String> {
        match entry("credentials")?.get_password() {
            Ok(s) => serde_json::from_str::<serde_json::Value>(&s).ok()
                .and_then(|v| v["u"].as_str().map(String::from)).map(Some).ok_or("Unreadable credentials.".into()),
            Err(keyring::Error::NoEntry) => Ok(None),
            Err(_) => Err("Unlock your keychain and retry.".into()),
        }
    }

    pub fn credentials(&self) -> Option<(String, String)> {
        let v: serde_json::Value = serde_json::from_str(&entry("credentials").ok()?.get_password().ok()?).ok()?;
        Some((v["u"].as_str()?.to_string(), v["p"].as_str()?.to_string()))
    }

    /// Deletes one stored file (nothing if it isn't there).
    pub fn remove(&self, name: &str) {
        let _ = std::fs::remove_file(self.dir.join(name));
    }

    /// Your campus id ("vellore", "chennai"). Plain text: it says which VTOP to use, nothing about you.
    pub fn campus(&self) -> String {
        std::fs::read_to_string(self.dir.join("campus")).map(|s| s.trim().to_string()).unwrap_or_default()
    }

    pub fn set_campus(&self, id: &str) {
        let _ = std::fs::write(self.dir.join("campus"), id);
    }

    /// Sign-out: nothing of the account stays behind, the key included. The campus stays picked.
    pub fn wipe(&self) {
        let campus = self.campus();
        if let Ok(e) = entry("credentials") {
            let _ = e.delete_credential();
        }
        if let Ok(e) = entry("vault-key") {
            let _ = e.delete_credential();
        }
        std::fs::remove_dir_all(&self.dir).ok();
        std::fs::create_dir_all(&self.dir).ok();
        std::fs::remove_dir_all(&self.previews).ok();
        std::fs::create_dir_all(&self.previews).ok();
        if !campus.is_empty() {
            self.set_campus(&campus);
        }
    }
}

fn existing_key(result: keyring::Result<String>) -> Result<Option<Vec<u8>>, String> {
    match result {
        Ok(value) => B64.decode(value).ok().filter(|k| k.len() == 32).map(Some).ok_or("Invalid vault key.".into()),
        Err(keyring::Error::NoEntry) => Ok(None),
        Err(_) => Err("Unlock your keychain and retry.".into()),
    }
}

#[test]
fn only_missing_key_allows_creation() {
    assert_eq!(existing_key(Ok(B64.encode([1;32]))).unwrap(), Some(vec![1;32]));
    assert_eq!(existing_key(Err(keyring::Error::NoEntry)).unwrap(), None);
    assert!(existing_key(Err(keyring::Error::BadEncoding(vec![]))).is_err());
    assert!(existing_key(Ok("bad".into())).is_err());
    assert!(existing_key(Ok(B64.encode([1;31]))).is_err());
}
