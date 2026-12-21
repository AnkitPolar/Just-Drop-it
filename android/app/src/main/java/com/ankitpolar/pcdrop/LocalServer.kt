package com.ankitpolar.pcdrop

import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.InputStream
import java.net.URLEncoder

data class SharedFile(val id: String, val name: String, val size: Long, val open: () -> InputStream)

internal class LocalServer(
    val self: Peer,
    private val save: (IncomingFile, InputStream) -> Unit,
    private val approve: (String, List<IncomingFile>, (Boolean) -> Unit) -> Unit,
    private val onLog: (TransferUpdate) -> Unit,
    private val host: String? = null,
    private val icon: (() -> InputStream)? = null
) : NanoHTTPD(host, self.port) {
    private val transfers = IncomingTransfers()
    private var tls: LocalServer? = null
    private var chunks: ChunkReceiver? = null
    private var certificate = ""
    var secureApproval = approve
    var code = ""
        private set

    fun startPaired(folder: java.io.File) {
        val identity = SecureIdentity()
        val port = if (self.port == 0) 0 else self.port + 20
        val secure = LocalServer(self.copy(port = port), save, secureApproval, onLog, host)
        secure.makeSecure(identity.sockets, arrayOf("TLSv1.2"))
        secure.chunks = ChunkReceiver(folder, secure.transfers, save, onLog)
        tls = secure
        certificate = identity.certificate
        code = identity.code
        try {
            secure.start(90_000, true)
            start(60_000, true)
        } catch (e: Exception) {
            stop()
            throw e
        }
    }

    override fun stop() {
        tls?.stop()
        chunks?.close()
        super.stop()
    }
    @Volatile var sharedFiles = emptyList<SharedFile>()
    @Volatile var peers = emptyList<Peer>()

    private fun json(value: Any): Response =
        newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", value.toString())
            .apply { addHeader("Cache-Control", "no-store") }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        val ip = session.remoteIpAddress
        val sid = session.parameters["session_id"]?.firstOrNull().orEmpty()
        val length = session.headers["content-length"]?.toLongOrNull() ?: -1
        val name = session.parameters["filename"]?.firstOrNull()
        val post = session.method == Method.POST
        return try {
            when {
                uri == "/" && session.method == Method.GET ->
                    newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", WEB_HTML)

                uri == "/icon.png" && icon != null ->
                    newChunkedResponse(Response.Status.OK, "image/png", icon.invoke())

                uri == "/pair" && tls != null ->
                    json(JSONObject().put("certificate", certificate).put("port", tls!!.listeningPort))

                uri == "/api/device" -> json(self.json())

                uri == "/api/devices" -> json(JSONObject().put("devices", JSONArray().apply {
                    peers.filter { it.ip != ip }.forEach { put(it.json().put("ip", it.ip)) }
                }))

                uri == "/api/files" && session.method == Method.GET -> json(JSONArray().apply {
                    sharedFiles.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("size", it.size)) }
                })

                uri == "/download" && session.method == Method.GET -> {
                    val id = session.parameters["id"]?.firstOrNull()
                    val sf = sharedFiles.find { it.id == id }
                        ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
                    val transfer = Transfer(sf.name, sf.size, onLog)
                    val stream = transfer.track(sf.open(), download = true)
                    transfer.start("Sending to browser")
                    val res = if (sf.size >= 0) {
                        newFixedLengthResponse(Response.Status.OK, "application/octet-stream", stream, sf.size)
                    } else {
                        newChunkedResponse(Response.Status.OK, "application/octet-stream", stream)
                    }
                    val encoded = URLEncoder.encode(sf.name, "UTF-8").replace("+", "%20")
                    res.addHeader("Content-Disposition", "attachment; filename*=UTF-8''$encoded")
                    res
                }

                uri == "/request_upload" && post -> {
                    require(length in 1L..1_048_576L)
                    val bytes = ByteArray(length.toInt())
                    DataInputStream(session.inputStream).readFully(bytes)
                    val (id, files) = transfers.request(ip, JSONObject(String(bytes, Charsets.UTF_8)))
                    approve(ip, files) { accepted ->
                        if (accepted) files.filter { it.skip }.forEach { transfers.cancel(id, ip, it.name) }
                        transfers.decide(id, accepted)
                    }
                    json(JSONObject().put("mode", if (chunks != null) "serial" else "stream").put("session_id", id).put("status", "pending"))
                }

                uri == "/approval_status" -> json(JSONObject().put("status", transfers.status(sid, ip)))

                (uri == "/cancel_session" || uri == "/cancel_file") && post -> {
                    chunks?.cancel(sid, ip, if (uri == "/cancel_file") name else null)
                    transfers.cancel(sid, ip, if (uri == "/cancel_file") name else null)
                    json(JSONObject().put("ok", true))
                }

                uri == "/status" && transfers.cancelled(sid, ip, name.orEmpty()) ->
                    newFixedLengthResponse(Response.Status.GONE, MIME_PLAINTEXT, "FILE_CANCELLED")

                (uri == "/upload_chunk" || uri == "/finalize") && post && chunks != null -> {
                    val file = IncomingFile(requireNotNull(name), session.parameters.getValue("total").first().toLong())
                    if (transfers.cancelled(sid, ip, file.name)) {
                        return newFixedLengthResponse(Response.Status.GONE, MIME_PLAINTEXT, "FILE_CANCELLED")
                            .apply { closeConnection(true) }
                    }
                    if (uri == "/upload_chunk") {
                        val offset = session.parameters.getValue("offset").first().toLong()
                        chunks!!.write(sid, ip, file, offset, length, session.inputStream)
                    } else {
                        chunks!!.finish(sid, ip, file)
                    }
                    newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "OK")
                }

                uri == "/upload" && post && chunks == null -> {
                    val file = IncomingFile(name.orEmpty(), length)
                    if (transfers.cancelled(sid, ip, file.name)) {
                        return newFixedLengthResponse(Response.Status.GONE, MIME_PLAINTEXT, "FILE_CANCELLED")
                            .apply { closeConnection(true) }
                    }
                    if (!transfers.claim(sid, ip, file)) {
                        return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT,
                            "Transfer not approved").apply { closeConnection(true) }
                    }
                    val transfer = Transfer(file.name.substringAfterLast('/'), file.size, onLog, receiving = true) { transfers.cancel(sid, ip, file.name) }
                    transfer.start("Receiving from $ip")
                    try {
                        save(file, transfer.track(session.inputStream) { transfers.cancelled(sid, ip, file.name) })
                        transfers.complete(sid)
                        transfer.finish("Saved to Downloads/Just Drop it")
                    } catch (e: Exception) {
                        if (transfers.cancelled(sid, ip, file.name)) {
                            transfer.finish("Cancelled", failed = true)
                            return newFixedLengthResponse(Response.Status.GONE, MIME_PLAINTEXT, "FILE_CANCELLED")
                                .apply { closeConnection(true) }
                        }
                        transfer.finish("Could not save the file. Check storage and Wi-Fi.", failed = true)
                        throw e
                    }
                    newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "OK")
                }

                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
            }
        } catch (e: Exception) {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT,
                e.message ?: "Transfer failed").apply { closeConnection(true) }
        }
    }

    companion object {
        private const val WEB_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<link rel="icon" href="/icon.png"><meta name="color-scheme" content="dark"><title>Just Drop it Mobile</title>
<style>
*{box-sizing:border-box;margin:0;padding:0}
body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;background:#09090b;color:#f4f4f5;padding:16px;display:flex;justify-content:center}
.card{background:#121216;border:1px solid #26262e;border-radius:20px;padding:20px;width:100%;max-width:480px}
h1{font-size:1.35rem;text-align:center;margin-bottom:4px}
p{color:#a1a1aa;font-size:.82rem;text-align:center;margin-bottom:16px}
.box{background:#09090b;border:1px dashed #2e2e38;border-radius:14px;padding:22px;text-align:center;cursor:pointer;margin-bottom:14px}
.btn{width:100%;padding:13px;border:none;border-radius:12px;background:#6366f1;color:#fff;font-weight:600;font-size:.95rem;cursor:pointer}
.btn:disabled{opacity:.45}
.sec{font-size:.75rem;text-transform:uppercase;color:#a1a1aa;font-weight:700;margin:18px 0 8px}
.item{background:#1a1a20;border:1px solid #26262e;border-radius:12px;padding:10px 12px;display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;gap:10px}
.name{font-size:.86rem;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;flex:1}
.dl{background:#10b981;color:#fff;text-decoration:none;padding:6px 12px;border-radius:9px;font-size:.78rem;font-weight:600}
.bar{height:6px;background:#1a1a20;border-radius:99px;overflow:hidden;margin-top:10px;display:none}
.fill{height:100%;width:0%;background:#38bdf8;transition:width .12s linear}
.st{text-align:center;font-size:.8rem;color:#38bdf8;margin-top:8px}
</style></head><body><div class="card">
<h1><img src="/icon.png" width="36" height="36" style="vertical-align:middle;margin-right:9px">Just Drop it</h1><p>Direct Phone ↔ Phone Transfer (No PC)</p>
<div class="box" onclick="document.getElementById('fi').click()">
<b>Tap to send files to this phone</b><br><small style="color:#a1a1aa">Works on iPhone, iPad &amp; Android</small>
<input id="fi" type="file" multiple hidden>
</div>
<button class="btn" id="sb" disabled onclick="sendAll()">Select Files to Send</button>
<div id="queue"></div>
<div class="bar" id="bar"><div class="fill" id="fill"></div></div>
<div class="st" id="st"></div>
<div class="sec">Files Shared By Host Phone</div>
<div id="list"><p style="margin:8px 0">Loading...</p></div>
<div class="sec">Nearby devices</div><div id="peers"></div>
</div><script>
let picked=[];const fi=document.getElementById('fi'),sb=document.getElementById('sb');
fi.onchange=()=>{picked=Array.from(fi.files);sb.disabled=!picked.length;sb.textContent=picked.length?('Send '+picked.length+' File(s)'):'Select Files to Send';};
async function sendAll(){
  sb.disabled=fi.disabled=true;
  const queue=document.getElementById('queue');
  queue.replaceChildren();
  const items=picked.map(f=>{
    const item={cancelled:false};
    const row=document.createElement('div');row.className='item';
    const label=document.createElement('span');label.className='name';label.textContent=f.name;
    const cancel=document.createElement('button');cancel.className='dl';cancel.textContent='Cancel';
    cancel.onclick=()=>{item.cancelled=true;cancel.disabled=true;cancel.textContent='Cancelled';item.x?.abort();};
    row.append(label,cancel);queue.append(row);item.cancel=cancel;return item;
  });
  let sent=0;
  const status=document.getElementById('st');
  try {
  status.textContent='Waiting for approval on the other phone…';
  const files=picked.map(f=>({name:f.name,size:f.size}));
  const r=await fetch('/request_upload',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({files})});
  if(!r.ok)throw Error('Could not start transfer. Check the other phone and retry.');
  const sid=(await r.json()).session_id;
  for(;;){
    await new Promise(resolve=>setTimeout(resolve,600));
    const poll=await fetch('/approval_status?session_id='+sid,{cache:'no-store'});
    const state=(await poll.json()).status;
    if(state==='approved')break;
    if(state!=='pending')throw Error('Transfer declined or expired.');
  }
  document.getElementById('bar').style.display='block';
  for(let i=0;i<picked.length;i++){
    const f=picked[i];document.getElementById('st').textContent='Sending '+f.name+' ('+(i+1)+'/'+picked.length+')...';
    const item=items[i];
    const params='?session_id='+encodeURIComponent(sid)+'&filename='+encodeURIComponent(f.name);
    const cancelRemote=()=>fetch('/cancel_file'+params,{method:'POST'});
    if(item.cancelled){await cancelRemote();continue;}
    await new Promise((res,rej)=>{
      const x=item.x=new XMLHttpRequest();x.onabort=()=>res();x.open('POST','/upload?session_id='+sid+'&filename='+encodeURIComponent(f.name),true);
      x.setRequestHeader('Content-Type','application/octet-stream');
      x.upload.onprogress=e=>{if(e.lengthComputable)document.getElementById('fill').style.width=((e.loaded/e.total)*100).toFixed(1)+'%';};
      x.onload=()=>{if(x.status===410){item.cancelled=true;res();}else if(x.status===200)res();else rej(Error('Could not save '+f.name));};
      x.onerror=()=>rej(Error('Connection lost. Check Wi-Fi and try again.'));x.send(f);
    });
    item.cancel.disabled=true;
    item.cancel.textContent=item.cancelled?'Cancelled':'Sent';
    if(item.cancelled)await cancelRemote();else sent++;
  }
  document.getElementById('fill').style.width='100%';
  document.getElementById('st').textContent='Sent '+sent+' of '+picked.length+' files';
  picked=[];fi.value='';sb.textContent='Select More Files';
  } catch(e) {
    status.textContent=e.message || 'Transfer interrupted. Check Wi-Fi and try again.';
  } finally {
    fi.disabled=false;sb.disabled=!picked.length;
  }
}
async function loadShared(){
  try{
    const r=await fetch('/api/files',{cache:'no-store'});const arr=await r.json();
    const el=document.getElementById('list');
    if(!arr.length){el.innerHTML='<p style="margin:6px 0">No files selected on host phone yet.</p>';return;}
    el.innerHTML=arr.map(function(f){return '<div class="item"><span class="name">'+f.name.replace(/</g,'&lt;')+'</span><a class="dl" href="/download?id='+encodeURIComponent(f.id)+'" download>Save</a></div>';}).join('');
  }catch(e){}
}
async function loadPeers(){
  const box=document.getElementById('peers');
  try{
    const r=await fetch('/api/devices',{cache:'no-store'});
    const data=await r.json();
    box.textContent='';
    for(const d of data.devices){
      const link=document.createElement('a');
      link.href='http://'+d.ip+':'+d.port+'/';
      link.className='item';link.style.color='#38bdf8';
      link.textContent='Open '+d.name+' • '+d.ip;
      box.appendChild(link);
    }
    if(!data.devices.length) box.textContent='No other Just Drop it devices found.';
  }catch(e){box.textContent='Check the Wi-Fi connection.';}
}
loadShared();loadPeers();setInterval(loadShared,3000);setInterval(loadPeers,3000);
</script></body></html>"""
    }
}
