# 🚀 How to Deploy Your Server to Render (Free 24/7 Worldwide Server)

By deploying your `server/` backend to Render, your server will have a **100% FREE, permanent worldwide HTTPS URL** (e.g. `https://collection-backend.onrender.com`). You will **NOT** need to keep your laptop on!

---

## Step-by-Step Deployment (2 Minutes)

### Step 1: Push Project to GitHub
1. Create a repository on [GitHub](https://github.com/new).
2. Push your project code to your GitHub repo.

### Step 2: Deploy on Render
1. Sign in to [Render.com](https://render.com) using your GitHub account.
2. Click **New +** ➔ **Web Service**.
3. Select your GitHub repository.
4. Render will automatically detect the project settings from `server/render.yaml`!
   - **Root Directory**: `server`
   - **Build Command**: `pip install -r requirements.txt`
   - **Start Command**: `uvicorn main:app --host 0.0.0.0 --port $PORT`
5. Select **Free Tier** ($0/month) and click **Create Web Service**.

---

## Step 3: Get Your Permanent URL
1. Once deployed (takes ~1 minute), Render will give you your permanent global URL at the top of your dashboard, e.g.:
   ```text
   https://collection-backend.onrender.com
   ```
2. Test it in your browser: `https://collection-backend.onrender.com/health` (should display `{"status":"ok"}`).
3. Access Admin Panel from any laptop or phone browser:
   ```text
   https://collection-backend.onrender.com/panel
   ```
   Admin Key: `collection_admin_secret_key_2026_secure`

---

## Step 4: Configure Android App
Open the COLLECTION app ➔ tap **Settings** ⚙️ ➔ paste your Render URL:
```text
https://collection-backend.onrender.com
```
Tap **SAVE**. All users worldwide can now view your collection 24/7!
