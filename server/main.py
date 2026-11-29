import os, json, secrets, re, uuid, sqlite3
from pathlib import Path
from datetime import datetime, timezone
from fastapi import FastAPI, UploadFile, File, Form, Header, HTTPException
from fastapi.responses import FileResponse, HTMLResponse

ROOT = Path(__file__).resolve().parent
DATA = ROOT / "data"
MEDIA = ROOT / "media"
DATA.mkdir(exist_ok=True)
MEDIA.mkdir(exist_ok=True)

# Load configuration from Environment Variables or config.json
KEY = os.environ.get("ADMIN_KEY")
LIMIT_MB = int(os.environ.get("MAX_UPLOAD_MB", "500"))

if not KEY:
    CFG = ROOT / "config.json"
    if CFG.exists():
        try:
            cfg_data = json.loads(CFG.read_text(encoding="utf-8"))
            KEY = cfg_data.get("admin_key", "")
            LIMIT_MB = int(cfg_data.get("max_upload_mb", 500))
        except Exception:
            pass

if not KEY or len(KEY) < 16 or KEY.startswith("CHANGE-THIS"):
    KEY = "collection_admin_secret_key_2026_secure"

LIMIT = LIMIT_MB * 1024 * 1024
DB = DATA / "collection.db"

app = FastAPI(title="RARE COLLECTION", version="2.4")

def conn():
    c = sqlite3.connect(DB)
    c.row_factory = sqlite3.Row
    return c

with conn() as c:
    c.execute("""CREATE TABLE IF NOT EXISTS posts(
        id TEXT PRIMARY KEY,
        collection_id TEXT NOT NULL,
        title TEXT NOT NULL DEFAULT '',
        body TEXT NOT NULL DEFAULT '',
        media_name TEXT,
        media_type TEXT NOT NULL,
        created_at TEXT NOT NULL,
        published INTEGER NOT NULL DEFAULT 1
    )""")
    # Migrate table if old check constraint exists
    try:
        c.execute("INSERT INTO posts (id, collection_id, title, body, media_name, media_type, created_at, published) VALUES ('test_migration', 'community', '', '', NULL, 'text', '', 1)")
        c.execute("DELETE FROM posts WHERE id='test_migration'")
    except sqlite3.IntegrityError:
        try:
            c.execute("ALTER TABLE posts RENAME TO posts_old")
            c.execute("""CREATE TABLE posts(
                id TEXT PRIMARY KEY,
                collection_id TEXT NOT NULL,
                title TEXT NOT NULL DEFAULT '',
                body TEXT NOT NULL DEFAULT '',
                media_name TEXT,
                media_type TEXT NOT NULL,
                created_at TEXT NOT NULL,
                published INTEGER NOT NULL DEFAULT 1
            )""")
            c.execute("INSERT INTO posts SELECT * FROM posts_old")
            c.execute("DROP TABLE posts_old")
        except Exception:
            pass

    c.execute("""CREATE TABLE IF NOT EXISTS channel_chat(
        id TEXT PRIMARY KEY,
        channel_id TEXT NOT NULL DEFAULT 'htankyaml',
        author TEXT NOT NULL DEFAULT 'Member',
        body TEXT NOT NULL,
        created_at TEXT NOT NULL
    )""")

def auth(k):
    if not k or not secrets.compare_digest(k, KEY):
        raise HTTPException(401, "Invalid admin key")

def dto(r):
    d = dict(r)
    raw_media = d.get("media_name")
    media_urls = []
    if raw_media:
        if raw_media.startswith("["):
            try:
                names = json.loads(raw_media)
                media_urls = ["/media/" + n for n in names]
            except Exception:
                media_urls = ["/media/" + raw_media]
        else:
            media_urls = ["/media/" + raw_media]

    d["media_urls"] = media_urls
    d["media_url"] = media_urls[0] if media_urls else None
    d["published"] = bool(d["published"])
    return d

@app.get("/")
def home():
    return {"app": "RARE COLLECTION", "status": "online", "panel": "/panel", "version": "2.4"}

@app.get("/health")
def health():
    return {"status": "ok", "app": "RARE COLLECTION", "version": "2.4", "time": datetime.now(timezone.utc).isoformat()}

@app.get("/posts")
def posts(collection: str | None = None, q: str | None = None):
    with conn() as c:
        sql = "SELECT * FROM posts WHERE published=1"
        args = []
        if collection:
            sql += " AND collection_id=?"
            args.append(collection)
        if q and q.strip():
            sql += " AND (title LIKE ? OR body LIKE ?)"
            term = f"%{q.strip()}%"
            args.extend([term, term])
        rows = c.execute(sql + " ORDER BY created_at DESC LIMIT 300", args).fetchall()
    return {"items": [dto(r) for r in rows]}

@app.get("/channels/{cid}/chat")
def get_chat(cid: str):
    with conn() as c:
        rows = c.execute("SELECT * FROM channel_chat WHERE channel_id=? ORDER BY created_at ASC LIMIT 100", (cid,)).fetchall()
    return {"items": [dict(r) for r in rows]}

@app.post("/channels/{cid}/chat")
async def post_chat(cid: str, author: str = Form("Member"), body: str = Form(...)):
    if not body.strip():
        raise HTTPException(400, "Message cannot be empty")
    msg_id = str(uuid.uuid4())
    created = datetime.now(timezone.utc).isoformat()
    clean_author = author.strip()[:40] if author.strip() else "Member"
    clean_body = body.strip()[:1000]
    with conn() as c:
        c.execute("INSERT INTO channel_chat VALUES (?,?,?,?,?)", (msg_id, cid, clean_author, clean_body, created))
        row = c.execute("SELECT * FROM channel_chat WHERE id=?", (msg_id,)).fetchone()
    return dict(row)

@app.delete("/admin/chat/{msg_id}")
def delete_chat_msg(msg_id: str, x_admin_key: str | None = Header(default=None)):
    auth(x_admin_key)
    with conn() as c:
        c.execute("DELETE FROM channel_chat WHERE id=?", (msg_id,))
    return {"deleted": True}

@app.get("/media/{filename}")
def media(filename: str):
    if not re.fullmatch(r"[0-9a-f]{32}\.[a-z0-9]{1,8}", filename):
        raise HTTPException(404, "Not found")
    p = MEDIA / filename
    if not p.is_file():
        raise HTTPException(404, "Not found")
    return FileResponse(p)

@app.post("/community/posts")
async def community_post(
    collection_id: str = Form(...),
    title: str = Form(""),
    body: str = Form(""),
    upload: UploadFile = File(...)
):
    if collection_id != "community":
        raise HTTPException(400, "Community uploads allowed only in community lounge")
    if not upload.filename:
        raise HTTPException(400, "No file selected")
    ext = Path(upload.filename).suffix.lower().lstrip(".")
    if ext not in {"jpg", "jpeg", "png", "webp", "gif", "mp4", "webm", "mov"}:
        raise HTTPException(415, "Only photo and video files are allowed in community lounge")

    media_type = "video" if ext in {"mp4", "webm", "mov"} else "image"

    raw = await upload.read(LIMIT + 1)
    if len(raw) > LIMIT:
        raise HTTPException(413, f"File exceeds {LIMIT_MB} MB limit")
    name = uuid.uuid4().hex + "." + ext
    (MEDIA / name).write_bytes(raw)
    pid = str(uuid.uuid4())
    created = datetime.now(timezone.utc).isoformat()
    with conn() as c:
        c.execute("INSERT OR REPLACE INTO posts VALUES(?,?,?,?,?,?,?,1)", (pid, "community", title[:180], body[:10000], name, media_type, created))
        row = c.execute("SELECT * FROM posts WHERE id=?", (pid,)).fetchone()
    return dto(row)

@app.post("/admin/posts")
async def add(
    collection_id: str = Form(...),
    title: str = Form(""),
    body: str = Form(""),
    media_type: str = Form("mixed"),
    uploads: list[UploadFile] = File(default=[]),
    upload: UploadFile | None = File(None),
    x_admin_key: str | None = Header(default=None)
):
    auth(x_admin_key)
    all_files = list(uploads)
    if upload and upload not in all_files:
        all_files.append(upload)

    saved_names = []
    has_image = False
    has_video = False

    for f in all_files:
        if not f.filename:
            continue
        ext = Path(f.filename).suffix.lower().lstrip(".")
        if ext not in {"jpg", "jpeg", "png", "webp", "gif", "mp4", "webm", "mov"}:
            raise HTTPException(415, f"Unsupported file format: {ext}")

        if ext in {"jpg", "jpeg", "png", "webp", "gif"}:
            has_image = True
        elif ext in {"mp4", "webm", "mov"}:
            has_video = True

        raw = await f.read(LIMIT + 1)
        if len(raw) > LIMIT:
            raise HTTPException(413, f"File {f.filename} exceeds {LIMIT_MB} MB limit")

        name = uuid.uuid4().hex + "." + ext
        (MEDIA / name).write_bytes(raw)
        saved_names.append(name)

    final_media_type = media_type
    if len(saved_names) > 1:
        final_media_type = "mixed" if (has_image and has_video) else ("video" if has_video else "image")
    elif len(saved_names) == 1:
        final_media_type = "video" if has_video else "image"
    else:
        final_media_type = "text"

    media_name_val = json.dumps(saved_names) if len(saved_names) > 1 else (saved_names[0] if saved_names else None)

    if not title.strip() and not body.strip() and not saved_names:
        raise HTTPException(400, "Post is empty")

    pid = str(uuid.uuid4())
    created = datetime.now(timezone.utc).isoformat()
    with conn() as c:
        c.execute("INSERT OR REPLACE INTO posts VALUES(?,?,?,?,?,?,?,1)", (pid, collection_id, title[:180], body[:10000], media_name_val, final_media_type, created))
        row = c.execute("SELECT * FROM posts WHERE id=?", (pid,)).fetchone()
    return dto(row)

@app.delete("/admin/posts/{pid}")
def delete(pid: str, x_admin_key: str | None = Header(default=None)):
    auth(x_admin_key)
    with conn() as c:
        row = c.execute("SELECT media_name FROM posts WHERE id=?", (pid,)).fetchone()
        if not row:
            raise HTTPException(404, "Post not found")
        c.execute("DELETE FROM posts WHERE id=?", (pid,))

        raw_media = row["media_name"]
        if raw_media:
            if raw_media.startswith("["):
                try:
                    for n in json.loads(raw_media):
                        (MEDIA / n).unlink(missing_ok=True)
                except Exception:
                    (MEDIA / raw_media).unlink(missing_ok=True)
            else:
                (MEDIA / raw_media).unlink(missing_ok=True)

    return {"deleted": True}

@app.get("/admin/list")
def admin_list(x_admin_key: str | None = Header(default=None)):
    auth(x_admin_key)
    with conn() as c:
        rows = c.execute("SELECT * FROM posts ORDER BY created_at DESC LIMIT 500").fetchall()
    return {"items": [dto(r) for r in rows]}

@app.get("/panel", response_class=HTMLResponse)
def panel():
    return PANEL

PANEL = r'''<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>RARE COLLECTION · Power Admin Panel</title><style>
*{box-sizing:border-box}body{margin:0;background:#050505;color:#f2f2f7;font:15px system-ui}main{max-width:960px;margin:auto;padding:24px}h1{letter-spacing:3.5px;font-size:24px;margin-bottom:4px}.muted{color:#8e8e93;font-size:13px}.card{background:#171717;border:1px solid #2c2c30;border-radius:20px;padding:22px;margin:16px 0}input,textarea,select,button{font:inherit;border-radius:12px;padding:13px;border:1px solid #3a3a40;background:#101014;color:white;width:100%;margin:8px 0}input:focus,textarea:focus,select:focus{outline:none;border-color:#c0c0c0}button{background:#c0c0c0;color:#050505;font-weight:700;border:0;cursor:pointer;transition:opacity 0.2s}button:hover{opacity:0.9}.danger{background:#8c3541;color:white;width:auto;padding:8px 14px;font-size:13px;border-radius:8px}.post{border-top:1px solid #2c2c30;padding:16px 0;overflow-wrap:anywhere}.file-drop{border:2px dashed #3a3a40;border-radius:14px;padding:20px;text-align:center;background:#101014;cursor:pointer;margin:8px 0}.file-drop:hover{border-color:#c0c0c0}.progress-bar{width:100%;background:#101014;border-radius:8px;height:10px;margin-top:10px;overflow:hidden;display:none}.progress-fill{width:0%;height:100%;background:#c0c0c0;transition:width 0.1s}@media(max-width:560px){main{padding:14px}}</style></head><body><main><h1>RARE COLLECTION</h1><div class="muted">POWER ADMIN PANEL · COMMUNITY LOUNGE & CHANNELS</div>
<section class="card" id="login"><h3>Admin access</h3><input id="key" type="password" placeholder="Admin Key"><button onclick="login()">UNLOCK PANEL</button><div id="loginmsg" class="muted" style="margin-top:8px"></div></section>
<section class="card" id="editor" hidden><h2>Create Group Post</h2><div class="muted">Select multiple photos & videos at once. Up to 500MB per file.</div><select id="collection"><option value="rare">Rare Collection</option><option value="gang">Gang</option><option value="night">ညဉ့်ငှက်နဲ့လူပျို</option><option value="htankyaml">Htan Kya Ml (Chat Room)</option><option value="community">Community Lounge (Member Uploads)</option></select><input id="title" maxlength="180" placeholder="Post title (optional)"><textarea id="body" rows="4" maxlength="10000" placeholder="Write something..."></textarea><select id="type"><option value="mixed">Auto detect (Photos & Videos)</option><option value="image">Photos only</option><option value="video">Videos only</option></select><div class="file-drop" onclick="$('file').click()"><div style="font-weight:bold;color:#f2f2f7">📁 Click or tap to select multiple photos & videos</div><div class="muted" id="fileCount" style="margin-top:4px">No files chosen</div></div><input id="file" type="file" multiple style="display:none" onchange="updateFileCount()"><button onclick="publish()">PUBLISH GROUP POST</button><div class="progress-bar" id="progressBar"><div class="progress-fill" id="progressFill"></div></div><div id="msg" class="muted" style="margin-top:8px"></div><h2 style="margin-top:28px">Published posts</h2><div style="display:flex;gap:10px"><input id="search" placeholder="Search posts..." oninput="filterPosts()" style="margin:0"></div><div id="posts"></div><button class="danger" onclick="logout()" style="margin-top:20px">LOCK PANEL</button></section></main>
<script>
let key='';let allPosts=[];const $=id=>document.getElementById(id);async function api(path,opt={}){opt.headers={...(opt.headers||{}),'X-Admin-Key':key};let r=await fetch(path,opt),j=await r.json().catch(()=>({}));if(!r.ok)throw Error(j.detail||r.statusText);return j}
async function login(){key=$('key').value;try{await api('/admin/list');sessionStorage.setItem('collection_admin_key',key);$('login').hidden=true;$('editor').hidden=false;refresh()}catch(e){$('loginmsg').textContent=e.message;key=''}}
function updateFileCount(){let files=$('file').files;$('fileCount').textContent=files.length?files.length+' file(s) selected':'No files chosen';}
function publish(){
  let files=$('file').files;
  let f=new FormData();
  f.append('collection_id',$('collection').value);
  f.append('title',$('title').value);
  f.append('body',$('body').value);
  f.append('media_type',$('type').value);
  for(let i=0;i<files.length;i++){f.append('uploads',files[i])}

  let bar=$('progressBar'), fill=$('progressFill'), msg=$('msg');
  bar.style.display='block';
  fill.style.width='0%';
  msg.textContent='Starting upload... 0%';

  let xhr=new XMLHttpRequest();
  xhr.open('POST','/admin/posts',true);
  xhr.setRequestHeader('X-Admin-Key',key);

  xhr.upload.onprogress=function(e){
    if(e.lengthComputable){
      let pct=Math.round((e.loaded/e.total)*100);
      fill.style.width=pct+'%';
      msg.textContent='Uploading... '+pct+'%';
    }
  };

  xhr.onload=function(){
    bar.style.display='none';
    if(xhr.status>=200&&xhr.status<300){
      msg.textContent='Published group post successfully!';
      $('title').value='';$('body').value='';$('file').value='';
      updateFileCount();
      refresh();
    }else{
      try{let j=JSON.parse(xhr.responseText);msg.textContent=j.detail||'Upload failed';}catch(e){msg.textContent='Upload failed ('+xhr.status+')';}
    }
  };

  xhr.onerror=function(){
    bar.style.display='none';
    msg.textContent='Network error during upload';
  };

  xhr.send(f);
}
async function refresh(){try{let j=await api('/admin/list');allPosts=j.items||[];renderPosts(allPosts)}catch(e){$('posts').textContent=e.message}}
function filterPosts(){let q=$('search').value.toLowerCase();let filtered=allPosts.filter(p=>(p.title||'').toLowerCase().includes(q)||(p.body||'').toLowerCase().includes(q)||(p.collection_id||'').toLowerCase().includes(q));renderPosts(filtered)}
function renderPosts(items){$('posts').innerHTML=items.map(p=>'<div class="post"><b>'+esc(p.title||p.media_type)+'</b><div class="muted">'+esc(p.collection_id)+' · '+esc(p.created_at)+'</div><p>'+esc(p.body||'')+'</p>'+(p.media_urls&&p.media_urls.length?p.media_urls.map(u=>'<div style="margin-top:4px"><a style="color:#c0c0c0" target="_blank" href="'+u+'">'+u+'</a></div>').join(''):'')+'<button class="danger" onclick="removePost(\''+p.id+'\')" style="margin-top:10px">DELETE</button></div>').join('')||'<p class="muted">No posts found.</p>'}
async function removePost(id){if(!confirm('Delete this post?'))return;try{let r=await fetch('/admin/posts/'+id,{method:'DELETE',headers:{'X-Admin-Key':key}});if(!r.ok)throw Error('Failed');refresh()}catch(e){alert(e.message)}}function esc(s){return String(s).replace(/[&<>\"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','\\"':'&quot;'}[c]))}function logout(){sessionStorage.removeItem('collection_admin_key');key='';$('editor').hidden=true;$('login').hidden=false;$('key').value=''}key=sessionStorage.getItem('collection_admin_key')||'';if(key)login();
</script></body></html>'''

if __name__ == "__main__":
    import uvicorn
    port = int(os.environ.get("PORT", 8000))
    uvicorn.run("main:app", host="0.0.0.0", port=port, reload=False)
