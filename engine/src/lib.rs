//! Shared direct-transfer engine. The platform owns its file picker and the
//! receive destination. No local paths or content URIs go on the wire.
use jni::{
    objects::{JByteArray, JObject, JString, JValue},
    JNIEnv,
};
use serde_json::{json, Value};
use std::{
    ffi::{c_char, CStr},
    fs::File,
    io::{self, BufReader, Read, Seek, SeekFrom},
    net::Ipv4Addr,
    sync::atomic::{AtomicBool, AtomicU64, Ordering::Relaxed},
    thread,
    time::{Duration, Instant},
};

const CHUNK: u64 = 16 * 1024 * 1024;
const BUFFER: usize = 512 * 1024;
const ACTIVE: i32 = 0;
const DONE: i32 = 1;
const SKIPPED: i32 = 2;
const FAILED: i32 = 3;
const WAITING: i32 = 4;
#[derive(Debug, PartialEq, Clone, Copy)]
#[repr(i32)]
enum Error {
    Network = 1,
    Declined = 2,
    Cancelled = 3,
    Source = 4,
    Protocol = 5,
    Timeout = 6,
    Pairing = 7,
}
type Result<T> = std::result::Result<T, Error>;
type Callback = extern "C" fn(i32, u64, i32) -> i32;

fn response(r: std::result::Result<ureq::Response, ureq::Error>) -> Result<ureq::Response> {
    match r {
        Ok(resp) if resp.status() == 200 => Ok(resp),
        Err(ureq::Error::Status(410, _)) => Err(Error::Cancelled),
        Err(ureq::Error::Transport(_)) => Err(Error::Network),
        _ => Err(Error::Protocol),
    }
}
// Consume small replies so subsequent chunks can reuse the connection.
fn ack(reply: std::result::Result<ureq::Response, ureq::Error>) -> Result<()> {
    let mut body = response(reply)?.into_reader().take(65536);
    io::copy(&mut body, &mut io::sink()).map_err(|_| Error::Network)?;
    Ok(())
}

fn json_reply(r: std::result::Result<ureq::Response, ureq::Error>) -> Result<Value> {
    serde_json::from_reader(response(r)?.into_reader().take(2_097_152)).map_err(|_| Error::Protocol)
}
struct Job<'a> {
    agent: &'a ureq::Agent,
    base: &'a str,
    session: &'a str,
    name: &'a str,
    size: u64,
    stream: bool,
    serial: bool,
}
impl Job<'_> {
    fn request(&self, method: &str, route: &str) -> ureq::Request {
        self.agent
            .request(method, &format!("{}/{}", self.base, route))
            .query("session_id", self.session)
            .query("filename", self.name)
            .query("total", &self.size.to_string())
    }
    fn upload(
        &self,
        source: &mut dyn Read,
        offset: u64,
        len: u64,
        progress: &mut dyn FnMut(u64) -> bool,
    ) -> Result<()> {
        let mut reader = Payload {
            source,
            remaining: len,
            progress,
            reported: 0,
            err: None,
        };
        let route = if self.stream {
            "upload"
        } else {
            "upload_chunk"
        };
        let reply = self
            .request("POST", route)
            .query("offset", &offset.to_string())
            .set("Content-Type", "application/octet-stream")
            .set("Content-Length", &len.to_string())
            .send(&mut reader);
        if let Some(e) = reader.err {
            return Err(e);
        }
        ack(reply)?;
        if reader.remaining != 0 {
            return Err(Error::Source);
        }
        Ok(())
    }
    fn cancel(&self) {
        let _ = ack(self.request("POST", "cancel_file").send_bytes(&[]));
    }
    fn remote_cancelled(&self) -> bool {
        matches!(
            self.request("GET", "status").call(),
            Err(ureq::Error::Status(410, _))
        )
    }
    fn finish(&self) -> Result<()> {
        if !self.stream {
            ack(self.request("POST", "finalize").send_bytes(&[]))?;
        }
        Ok(())
    }
}

// Keep progress callbacks off the hot path, even for slow or fragmented providers.
struct Payload<'a> {
    source: &'a mut dyn Read,
    remaining: u64,
    progress: &'a mut dyn FnMut(u64) -> bool,
    reported: u64,
    err: Option<Error>,
}
impl Read for Payload<'_> {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        if self.remaining == 0 || buf.is_empty() {
            return Ok(0);
        }
        let max = self.remaining.min(buf.len() as u64) as usize;
        let n = match self.source.read(&mut buf[..max]) {
            Ok(n) if n > 0 => n,
            _ => {
                self.err = Some(Error::Source);
                return Err(io::Error::other("input truncated"));
            }
        };
        self.remaining -= n as u64;
        self.reported += n as u64;
        if self.reported >= 262144 || self.remaining == 0 {
            if !(self.progress)(self.reported) {
                self.err = Some(Error::Cancelled);
                return Err(io::Error::other("cancelled"));
            }
            self.reported = 0;
        }
        Ok(n)
    }
}
trait Host {
    fn event(&mut self, index: i32, bytes: u64, state: i32) -> bool;
    fn send(&mut self, index: i32, item: &Value, job: &Job) -> Result<()>;
}

struct Desktop(Callback);
impl Host for Desktop {
    fn event(&mut self, i: i32, n: u64, s: i32) -> bool {
        (self.0)(i, n, s) != 0
    }
    fn send(&mut self, i: i32, item: &Value, job: &Job) -> Result<()> {
        let path = item["path"].as_str().ok_or(Error::Source)?;
        let callback = self.0;
        let next = AtomicU64::new(0);
        let sent = AtomicU64::new(0);
        let stopped = AtomicBool::new(false);
        let parts = if job.stream {
            1
        } else {
            job.size.div_ceil(CHUNK).max(1)
        };
        let ceiling = if job.serial { 1 } else { 6 };
        let lanes = AtomicU64::new(ceiling.min(2));
        let worker = |lane: u64| -> Result<()> {
            let mut input =
                BufReader::with_capacity(BUFFER, File::open(path).map_err(|_| Error::Source)?);
            loop {
                while lane >= lanes.load(Relaxed) {
                    if stopped.load(Relaxed) || next.load(Relaxed) >= parts {
                        return Ok(());
                    }
                    thread::sleep(Duration::from_millis(50));
                }
                let part = next.fetch_add(1, Relaxed);
                if part >= parts || stopped.load(Relaxed) {
                    return Ok(());
                }
                let offset = part * CHUNK;
                let len = if job.stream {
                    job.size
                } else {
                    CHUNK.min(job.size - offset)
                };
                for attempt in 0..=RETRIES {
                    let start = Instant::now();
                    if stopped.load(Relaxed) || callback(i, sent.load(Relaxed), ACTIVE) == 0 {
                        return Err(Error::Cancelled);
                    }
                    input
                        .seek(SeekFrom::Start(offset))
                        .map_err(|_| Error::Source)?;
                    let mut counted = 0;
                    let res = job.upload(&mut input, offset, len, &mut |delta| {
                        counted += delta;
                        let total = sent.fetch_add(delta, Relaxed) + delta;
                        !stopped.load(Relaxed) && callback(i, total, ACTIVE) != 0
                    });
                    match res {
                        Ok(()) => {
                            let _ = lanes.fetch_update(Relaxed, Relaxed, |n| {
                                Some(tune(n, ceiling, len, start.elapsed()))
                            });
                            break;
                        }
                        Err(Error::Network) if !job.stream && attempt < RETRIES => {
                            lanes.store(1, Relaxed);
                            sent.fetch_sub(counted, Relaxed);
                            if job.remote_cancelled() {
                                return Err(Error::Cancelled);
                            }
                            retry_wait(attempt, || {
                                !stopped.load(Relaxed) && callback(i, sent.load(Relaxed), 6) != 0
                            })?;
                        }
                        Err(e) => return Err(e),
                    }
                }
            }
        };
        let error = std::sync::Mutex::new(None);
        thread::scope(|s| {
            let mut handles = vec![];
            for lane in 0..parts.min(ceiling) {
                let worker = &worker;
                let stopped = &stopped;
                let error = &error;
                handles.push(s.spawn(move || {
                    if let Err(e) = worker(lane) {
                        if !stopped.swap(true, Relaxed) {
                            *error.lock().unwrap() = Some(e);
                        }
                    }
                }));
            }
            for h in handles {
                h.join().map_err(|_| Error::Source)?;
            }
            Ok(())
        })?;
        error.into_inner().unwrap().map_or(Ok(()), Err)
    }
}

const RETRIES: u32 = 10;
fn retry_wait(attempt: u32, mut active: impl FnMut() -> bool) -> Result<()> {
    for _ in 0..(3 << attempt.min(4)) {
        if !active() {
            return Err(Error::Cancelled);
        }
        thread::sleep(Duration::from_millis(100));
    }
    Ok(())
}

fn tune(n: u64, ceiling: u64, bytes: u64, elapsed: Duration) -> u64 {
    let rate = bytes as f64 / elapsed.as_secs_f64().max(0.001) / 1048576.0;
    if rate < 2.0 {
        (n / 2).max(1)
    } else if rate > 8.0 {
        (n + 1).min(ceiling)
    } else {
        n
    }
}

fn identity() -> Option<String> {
    let rcgen::CertifiedKey { cert, key_pair } =
        rcgen::generate_simple_self_signed(vec!["justdrop.local".to_string()]).ok()?;
    Some(format!(
        "{}:{}",
        hex::encode(cert.der()),
        hex::encode(key_pair.serialize_der())
    ))
}

// The secret stays inside this process and is never part of the discovery response.
#[no_mangle]
pub unsafe extern "C" fn jd_identity(out: *mut u8, capacity: usize) -> usize {
    let Some(text) = identity() else { return 0 };
    if out.is_null() || text.len() >= capacity {
        return 0;
    }
    std::ptr::copy_nonoverlapping(text.as_ptr(), out, text.len());
    text.len()
}
#[no_mangle]
pub extern "system" fn Java_com_ankitpolar_pcdrop_SecureIdentity_generate<'a>(
    env: JNIEnv<'a>,
    _obj: JObject<'a>,
) -> JString<'a> {
    env.new_string(identity().unwrap_or_default())
        .unwrap_or_else(|_| JString::default())
}

fn pair(ip: Ipv4Addr, port: u64, host: &mut impl Host) -> Result<(ureq::Agent, String)> {
    use sha2::{Digest, Sha256};
    let discovery = ureq::AgentBuilder::new()
        .redirects(0)
        .timeout(Duration::from_secs(5))
        .build();
    let info = json_reply(discovery.get(&format!("http://{ip}:{port}/pair")).call())
        .map_err(|_| Error::Pairing)?;
    let tls_port = info["port"]
        .as_u64()
        .filter(|p| (1..=65535).contains(p))
        .ok_or(Error::Pairing)? as u16;
    let der = hex::decode(
        info["certificate"]
            .as_str()
            .filter(|s| s.len() < 8192)
            .ok_or(Error::Pairing)?,
    )
    .map_err(|_| Error::Pairing)?;
    let hash = Sha256::digest(&der);
    let code = hash[..6].iter().fold(0u64, |a, &b| (a << 8) | b as u64);
    let mut roots = rustls::RootCertStore::empty();
    roots.add(der.into()).map_err(|_| Error::Pairing)?;
    if !host.event(-1, code, 5) {
        return Err(Error::Pairing);
    }
    let config = rustls::ClientConfig::builder()
        .with_root_certificates(roots)
        .with_no_client_auth();
    let addr = std::net::SocketAddr::new(ip.into(), tls_port);
    let agent = ureq::AgentBuilder::new()
        .redirects(0)
        .resolver(move |_: &str| Ok(vec![addr]))
        .tls_config(std::sync::Arc::new(config))
        .timeout_connect(Duration::from_secs(5))
        .timeout_read(Duration::from_secs(90))
        .timeout_write(Duration::from_secs(30))
        .build();
    Ok((agent, format!("https://justdrop.local:{tls_port}")))
}

fn run(data: &str, host: &mut impl Host) -> Result<()> {
    let settings: Value = serde_json::from_str(data).map_err(|_| Error::Protocol)?;
    let ip: Ipv4Addr = settings["host"]
        .as_str()
        .and_then(|s| s.parse().ok())
        .ok_or(Error::Protocol)?;
    let port = settings["port"]
        .as_u64()
        .filter(|p| (1..=65535).contains(p))
        .ok_or(Error::Protocol)?;
    let files = settings["files"]
        .as_array()
        .filter(|a| !a.is_empty() && a.len() <= 5000)
        .ok_or(Error::Protocol)?;
    let mut total = 0u64;
    let mut manifest = vec![];
    for file in files {
        let size = file["size"].as_u64().ok_or(Error::Source)?;
        let name = file["name"].as_str().ok_or(Error::Source)?;
        total = total.checked_add(size).ok_or(Error::Source)?;
        manifest.push(json!({"size":size,"name":name}));
    }
    let (agent, base) = pair(ip, port, host)?;
    let payload = json!({"files":manifest,"device":settings["device"],"total_bytes":total});
    let offer = json_reply(
        agent
            .post(&format!("{base}/request_upload"))
            .set("Content-Type", "application/json")
            .send_bytes(payload.to_string().as_bytes()),
    )?;
    let sid = offer["session_id"].as_str().ok_or(Error::Protocol)?;
    let stream = offer["mode"] == "stream";
    let deadline = Instant::now() + Duration::from_secs(120);
    let mut status = offer["status"].clone();
    let mut skipped = vec![false; files.len()];
    let job = |idx: usize| Job {
        agent: &agent,
        base: &base,
        session: sid,
        name: manifest[idx]["name"].as_str().unwrap(),
        size: manifest[idx]["size"].as_u64().unwrap(),
        stream,
        serial: offer["mode"] == "serial",
    };
    let mut transfer = || -> Result<()> {
        while status == "pending" {
            if Instant::now() > deadline {
                return Err(Error::Timeout);
            }
            if !host.event(-1, 0, WAITING) {
                return Err(Error::Cancelled);
            }
            thread::sleep(Duration::from_millis(250));
            status = json_reply(
                agent
                    .get(&format!("{base}/approval_status"))
                    .query("session_id", sid)
                    .call(),
            )?["status"]
                .clone();
        }
        if status != "approved" {
            return Err(Error::Declined);
        }
        // Remove queued skips before opening any providers.
        for (idx, skip) in skipped.iter_mut().enumerate() {
            if !host.event(idx as i32, 0, WAITING) {
                job(idx).cancel();
                host.event(idx as i32, 0, SKIPPED);
                *skip = true;
            }
        }
        let mut done = 0;
        let mut failed = false;
        for (idx, item) in files.iter().enumerate() {
            if skipped[idx] {
                continue;
            }
            let i = idx as i32;
            let task = job(idx);
            let result = if !host.event(i, 0, ACTIVE) {
                Err(Error::Cancelled)
            } else {
                host.send(i, item, &task).and_then(|_| task.finish())
            };
            match result {
                Ok(()) => {
                    done += 1;
                    host.event(i, task.size, DONE);
                }
                Err(e) => {
                    let cancel = e == Error::Cancelled
                        || task.remote_cancelled()
                        || !host.event(i, 0, WAITING);
                    task.cancel();
                    if !cancel {
                        failed = true;
                    }
                    host.event(i, 0, if cancel { SKIPPED } else { FAILED });
                }
            }
        }
        if failed {
            Err(Error::Network)
        } else if done == 0 {
            Err(Error::Cancelled)
        } else {
            Ok(())
        }
    };
    let result = transfer();
    if result.is_err() && status == "pending" {
        let _ = agent
            .post(&format!("{base}/cancel_session"))
            .query("session_id", sid)
            .send_bytes(&[]);
    }
    result
}

/// # Safety
/// The caller must supply a live NUL-terminated UTF-8 string and keep the
/// thread-safe callback alive until this synchronous call returns.
#[no_mangle]
pub unsafe extern "C" fn jd_send(data: *const c_char, callback: Callback) -> i32 {
    if data.is_null() {
        return Error::Protocol as i32;
    }
    match CStr::from_ptr(data).to_str() {
        Ok(s) => run(s, &mut Desktop(callback)).map_or_else(|e| e as i32, |_| 0),
        Err(_) => Error::Protocol as i32,
    }
}

// Android providers can be pipes. Read in order, never seek or stage a second copy.
struct Android<'local> {
    env: std::cell::RefCell<JNIEnv<'local>>,
    owner: JObject<'local>,
    buffer: JByteArray<'local>,
}
impl Android<'_> {
    fn notify(&self, i: i32, n: u64, state: i32) -> bool {
        self.env
            .borrow_mut()
            .call_method(
                &self.owner,
                "event",
                "(IJI)Z",
                &[JValue::Int(i), JValue::Long(n as i64), JValue::Int(state)],
            )
            .and_then(|v| v.z())
            .unwrap_or(false)
    }
}
struct Provider<'a, 'local>(&'a Android<'local>, i32);
impl Read for Provider<'_, '_> {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        let mut env = self.0.env.borrow_mut();
        let len = buf.len().min(BUFFER);
        let n = env
            .call_method(
                &self.0.owner,
                "read",
                "(I[BI)I",
                &[
                    JValue::Int(self.1),
                    JValue::Object(&self.0.buffer),
                    JValue::Int(len as i32),
                ],
            )
            .and_then(|v| v.i())
            .map_err(io::Error::other)?;
        if n <= 0 || n as usize > len {
            return Ok(0);
        }
        // jbyte is signed but has identical size and alignment to u8.
        let target =
            unsafe { std::slice::from_raw_parts_mut(buf.as_mut_ptr().cast::<i8>(), n as usize) };
        env.get_byte_array_region(&self.0.buffer, 0, target)
            .map_err(io::Error::other)?;
        Ok(n as usize)
    }
}
impl Host for Android<'_> {
    fn event(&mut self, i: i32, n: u64, s: i32) -> bool {
        self.notify(i, n, s)
    }
    fn send(&mut self, i: i32, _: &Value, job: &Job) -> Result<()> {
        let mut reader = BufReader::with_capacity(BUFFER, Provider(self, i));
        let mut offset = 0;
        if job.stream {
            return Err(Error::Protocol);
        }
        // Android content providers may be pipes. Keep just the unacknowledged chunk.
        let mut window = 4 * 1024 * 1024;
        let mut buf = Vec::new();
        loop {
            let length = (if job.serial { window } else { CHUNK }).min(job.size - offset);
            buf.resize(length as usize, 0);
            reader.read_exact(&mut buf).map_err(|_| Error::Source)?;
            for attempt in 0..=RETRIES {
                if !self.notify(i, offset, ACTIVE) {
                    return Err(Error::Cancelled);
                }
                let start = Instant::now();
                let mut sent = offset;
                let res = job.upload(&mut &buf[..], offset, length, &mut |n| {
                    sent += n;
                    self.notify(i, sent, ACTIVE)
                });
                match res {
                    Ok(()) => {
                        window = tune(window >> 20, 16, length, start.elapsed()) << 20;
                        break;
                    }
                    Err(Error::Network) if attempt < RETRIES => {
                        window = 1 << 20;
                        if job.remote_cancelled() {
                            return Err(Error::Cancelled);
                        }
                        retry_wait(attempt, || self.notify(i, offset, 6))?;
                    }
                    Err(e) => return Err(e),
                }
            }
            offset += length;
            if offset >= job.size {
                return Ok(());
            }
        }
    }
}
#[no_mangle]
pub extern "system" fn Java_com_ankitpolar_pcdrop_RustSender_sendNative<'a>(
    mut env: JNIEnv<'a>,
    owner: JObject<'a>,
    input: JString<'a>,
) -> i32 {
    let Ok(text) = env.get_string(&input) else {
        return Error::Protocol as i32;
    };
    let text: String = text.into();
    let Ok(buffer) = env.new_byte_array(BUFFER as i32) else {
        return Error::Source as i32;
    };
    run(
        &text,
        &mut Android {
            env: std::cell::RefCell::new(env),
            owner,
            buffer,
        },
    )
    .map_or_else(|e| e as i32, |_| 0)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn adaptive_lanes_stay_bounded() {
        let sec = Duration::from_secs(1);
        assert_eq!(tune(2, 6, CHUNK, sec), 3);
        assert_eq!(tune(6, 6, CHUNK, sec), 6);
        assert_eq!(tune(6, 6, 1024, sec), 3);
        assert_eq!(tune(1, 1, 1024, sec), 1);
        assert_eq!(retry_wait(0, || false), Err(Error::Cancelled));
    }
    #[test]
    fn interrupted_and_cancelled_payloads_do_not_report_success() {
        for (len, expected) in [(3, Error::Source), (2, Error::Cancelled)] {
            let mut input = &b"ok"[..];
            let mut body = Payload {
                source: &mut input,
                remaining: len,
                reported: 0,
                progress: &mut |_| false,
                err: None,
            };
            assert!(body.read_to_end(&mut vec![]).is_err());
            assert_eq!(body.err, Some(expected));
        }
    }
    #[test]
    fn body_is_bounded_and_reports_exact_progress() {
        let mut bytes = 0;
        let mut input = &b"hello world"[..];
        let mut body = Payload {
            source: &mut input,
            remaining: 5,
            reported: 0,
            progress: &mut |n| {
                bytes += n;
                true
            },
            err: None,
        };
        let mut output = vec![];
        body.read_to_end(&mut output).unwrap();
        assert_eq!(output, b"hello");
        assert_eq!(bytes, 5);
        assert_eq!(input, b" world");
    }
}
