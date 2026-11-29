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
LIMIT_MB = int(os.environ.get("MAX_UPLOAD_MB", "150"))

if not KEY:
    CFG = ROOT / "config.json"
    if CFG.exists():
        try:
            cfg_data = json.loads(CFG.read_text(encoding="utf-8"))
            KEY = cfg_data.get("admin_key", "")
            LIMIT_MB = int(cfg_data.get("max_upload_mb", 150))
        except Exception:
            pass

if not KEY or len(KEY) < 16 or KEY.startswith("CHANGE-THIS"):
    KEY = "collection_admin_secret_key_2026_secure"

LIMIT = LIMIT_MB * 1024 * 1024
DB = DATA / "collection.db"

app = FastAPI(title="COLLECTION", version="1.2")

def conn():
    c = sqlite3.connect(DB)
    c.row_factory = sqlite3.Row
    return c

with conn() as c:
    c.execute("""CREATE TABLE IF NOT EXISTS posts(
        id TEXT PRIMARY KEY,
        collection_id TEXT NOT NULL CHECK(collection_id IN ('rare','gang','night')),
        title TEXT NOT NULL DEFAULT '',
        body TEXT NOT NULL DEFAULT '',
        media_name TEXT,
        media_type TEXT NOT NULL CHECK(media_type IN ('text','image','video')),
        created_at TEXT NOT NULL,
        published INTEGER NOT NULL DEFAULT 1
    )""")

def auth(k):
    if not k or not secrets.compare_digest(k, KEY):
        raise HTTPException(401, "Invalid admin key")

def dto(r):
    d = dict(r)
    d["media_url"] = ("/media/" + d["media_name"]) if d.get("media_name") else None
    d["published"] = bool(d["published"])
    return d

@app.get("/")
def home():
    return {"app": "COLLECTION", "status": "online", "panel": "/panel"}

@app.get("/health")
def health():
    return {"status": "ok", "app": "COLLECTION", "time": datetime.now(timezone.utc).isoformat()}

@app.get("/posts")
def posts(collection: str | None = None):
    if collection and collection not in ("rare", "gang", "night"):
        raise HTTPException(400, "Unknown collection")
    with conn() as c:
        sql = "SELECT * FROM posts WHERE published=1"
        args = ()
        if collection:
            sql += " AND collection_id=?"
            args = (collection,)
        rows = c.execute(sql + " ORDER BY created_at DESC LIMIT 200", args).fetchall()
    return {"items": [dto(r) for r in rows]}

@app.get("/media/{filename}")
def media(filename: str):
    if not re.fullmatch(r"[0-9a-f]{32}\.[a-z0-9]{1,8}", filename):
        raise HTTPException(404, "Not found")
    p = MEDIA / filename
    if not p.is_file():
        raise HTTPException(404, "Not found")
    return FileResponse(p)

@app.post("/admin/posts")
async def add(
    collection_id: str = Form(...),
    title: str = Form(""),
    body: str = Form(""),
    media_type: str = Form("text"),
    upload: UploadFile | None = File(None),
    x_admin_key: str | None = Header(default=None)
):
    auth(x_admin_key)
    if collection_id not in ("rare", "gang", "night") or media_type not in ("text", "image", "video"):
        raise HTTPException(400, "Invalid collection or media type")

    media_name = None
    if upload and upload.filename:
        ext = Path(upload.filename).suffix.lower().lstrip(".")
        if ext not in {"jpg", "jpeg", "png", "webp", "gif", "mp4", "webm", "mov"}:
            raise HTTPException(415, "Unsupported file format")
        if media_type == "image" and ext not in {"jpg", "jpeg", "png", "webp", "gif"}:
            raise HTTPException(415, "Not an image")
        if media_type == "video" and ext not in {"mp4", "webm", "mov"}:
            raise HTTPException(415, "Not a video")
        if media_type == "text":
            raise HTTPException(400, "Select image or video")

        raw = await upload.read(LIMIT + 1)
        if len(raw) > LIMIT:
            raise HTTPException(413, f"File exceeds {LIMIT_MB} MB limit")

        media_name = uuid.uuid4().hex + "." + ext
        (MEDIA / media_name).write_bytes(raw)

    if not title.strip() and not body.strip() and not media_name:
        raise HTTPException(400, "Post is empty")

    pid = str(uuid.uuid4())
    created = datetime.now(timezone.utc).isoformat()
    with conn() as c:
        c.execute("INSERT INTO posts VALUES(?,?,?,?,?,?,?,1)", (pid, collection_id, title[:180], body[:10000], media_name, media_type, created))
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
    if row["media_name"]:
        (MEDIA / row["media_name"]).unlink(missing_ok=True)
    return {"deleted": True}

@app.get("/admin/list")
def admin_list(x_admin_key: str | None = Header(default=None)):
    auth(x_admin_key)
    with conn() as c:
        rows = c.execute("SELECT * FROM posts ORDER BY created_at DESC LIMIT 300").fetchall()
    return {"items": [dto(r) for r in rows]}

@app.get("/panel", response_class=HTMLResponse)
def panel():
    return PANEL

PANEL = r'''<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>COLLECTION Admin</title><style>
*{box-sizing:border-box}body{margin:0;background:#090b10;color:#f4f5f8;font:15px system-ui}main{max-width:900px;margin:auto;padding:22px}h1{letter-spacing:3px}.muted{color:#9aa3b2}.card{background:#151923;border:1px solid #252c3a;border-radius:18px;padding:18px;margin:14px 0}input,textarea,select,button{font:inherit;border-radius:10px;padding:12px;border:1px solid #343d4f;background:#0f131c;color:white;width:100%;margin:6px 0}button{background:#d8b56d;color:#111;font-weight:700;border:0;cursor:pointer}.danger{background:#8c3541;color:white}.post{border-top:1px solid #303746;padding:12px 0;overflow-wrap:anywhere}@media(max-width:560px){main{padding:14px}}</style></head><body><main><h1>COLLECTION</h1><div class="muted">ADMIN CONTROL PANEL · LAPTOP / PHONE / RENDER</div>
<section class="card" id="login"><h3>Admin access</h3><input id="key" type="password" placeholder="Admin Key"><button onclick="login()">UNLOCK PANEL</button><div id="loginmsg" class="muted"></div></section>
<section class="card" id="editor" hidden><h2>Create post</h2><select id="collection"><option value="rare">Rare Collection</option><option value="gang">Gang</option><option value="night">ညဉ့်ငှက်နဲ့လူပျို</option></select><input id="title" maxlength="180" placeholder="Post title (optional)"><textarea id="body" rows="4" maxlength="10000" placeholder="Write something..."></textarea><select id="type"><option value="text">Text only</option><option value="image">Image</option><option value="video">Video</option></select><input id="file" type="file"><div class="muted">Max upload limit configured.</div><button onclick="publish()">PUBLISH POST</button><div id="msg" class="muted"></div><h2>Published posts</h2><button onclick="refresh()">REFRESH LIST</button><div id="posts"></div><button class="danger" onclick="logout()">LOCK PANEL</button></section></main>
<script>
let key='';const $=id=>document.getElementById(id);async function api(path,opt={}){opt.headers={...(opt.headers||{}),'X-Admin-Key':key};let r=await fetch(path,opt),j=await r.json().catch(()=>({}));if(!r.ok)throw Error(j.detail||r.statusText);return j}
async function login(){key=$('key').value;try{await api('/admin/list');sessionStorage.setItem('collection_admin_key',key);$('login').hidden=true;$('editor').hidden=false;refresh()}catch(e){$('loginmsg').textContent=e.message;key=''}}
async function publish(){try{let f=new FormData();f.append('collection_id',$('collection').value);f.append('title',$('title').value);f.append('body',$('body').value);f.append('media_type',$('type').value);if($('file').files[0])f.append('upload',$('file').files[0]);await api('/admin/posts',{method:'POST',body:f});$('msg').textContent='Published successfully';$('title').value='';$('body').value='';$('file').value='';refresh()}catch(e){$('msg').textContent=e.message}}
async function refresh(){try{let j=await api('/admin/list');$('posts').innerHTML=j.items.map(p=>'<div class="post"><b>'+esc(p.title||p.media_type)+'</b><div class="muted">'+esc(p.collection_id)+' · '+esc(p.created_at)+'</div><p>'+esc(p.body||'')+'</p>'+(p.media_url?'<a style="color:#d8b56d" target="_blank" href="'+p.media_url+'">Open media</a>':'')+'<button class="danger" onclick="removePost(\''+p.id+'\')">DELETE</button></div>').join('')||'<p class="muted">No posts yet.</p>'}catch(e){$('posts').textContent=e.message}}
async function removePost(id){if(!confirm('Delete this post?'))return;try{await api('/admin/posts/'+id,{method:'DELETE'});refresh()}catch(e){alert(e.message)}}function esc(s){return String(s).replace(/[&<>\"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','\\"':'&quot;'}[c]))}function logout(){sessionStorage.removeItem('collection_admin_key');key='';$('editor').hidden=true;$('login').hidden=false;$('key').value=''}key=sessionStorage.getItem('collection_admin_key')||'';if(key)login();
</script></body></html>'''

if __name__ == "__main__":
    import uvicorn
    port = int(os.environ.get("PORT", 8000))
    uvicorn.run("main:app", host="0.0.0.0", port=port, reload=False)
