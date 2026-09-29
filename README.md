# PeerLink — File Sharing Application

PeerLink is a web-based file sharing application where anyone can upload a file, get an invite code, and the receiver can use that code to download the file. No accounts, no login required.

---

## Features

- Share any file type — documents, images, ZIPs, videos, etc.
- Invite code based sharing — no account or login needed
- Drag & drop file upload
- One-click invite code copy
- Clean and minimal UI

---

## Tech Stack

| Layer          | Technology                           |
|----------------|--------------------------------------|
| Frontend       | Next.js 14, TypeScript, Tailwind CSS |
| Backend        | Java 17, Built-in HTTP Server        |
| Build Tool     | Maven (backend), npm (frontend)      |
| Process Manager| PM2                                  |
| Reverse Proxy  | Nginx                                |
| Hosting        | AWS Lightsail (Ubuntu)               |

---

## Project Structure

```
PeerLink/
├── src/main/java/p2p/
│   ├── App.java                  # Entry point — starts HTTP server on port 8080
│   ├── controller/
│   │   └── FileController.java   # Handles /upload and /download HTTP routes
│   ├── service/
│   │   └── FileSharer.java       # Opens a ServerSocket per uploaded file
│   └── utils/
│       └── UploadUtils.java      # Port generation utility
├── ui/
│   └── src/
│       ├── app/
│       │   └── page.tsx          # Main page — upload/download tabs
│       └── components/
│           ├── FileUpload.tsx    # Drag & drop upload component
│           ├── FileDownload.tsx  # Invite code input component
│           └── InviteCode.tsx    # Generated code display component
├── pom.xml                       # Maven dependencies
├── vps-setup.sh                  # VPS setup script
└── README.md
```

---

## Architecture

```
                         AWS Lightsail VPS
              ┌────────────────────────────────────┐
              │                                    │
Browser ─────►│  Nginx (port 80)                   │
              │       │                            │
              │       ├── /api/* ────────────────► │  Java Backend (port 8080)
              │       │                            │  ├── /upload handler
              │       │                            │  ├── /download handler
              │       │                            │  └── ServerSocket per file
              │       │                            │
              │       └── /*   ────────────────►   │  Next.js Frontend (port 3000)
              │                                    │
              └────────────────────────────────────┘
```

- **Nginx** acts as a reverse proxy — routes `/api/*` requests to the Java backend, everything else to Next.js
- **Java Backend** handles file uploads, saves them to disk, and opens a dedicated `ServerSocket` for each file
- **Next.js Frontend** serves the UI in the browser

---

## How It Works

PeerLink works in two phases — **sending** and **receiving**. Both go through the VPS; the file is never transferred directly between two browsers.

---

### Phase 1 — Sending a File

**Step 1: Sender selects a file**

The sender opens PeerLink in the browser, drags & drops a file (or clicks to select one), and hits upload. The browser sends the file to the VPS over HTTP.

**Step 2: Backend saves the file to disk**

The Java backend receives the file, gives it a unique name (UUID prefix to avoid conflicts), and saves it to `/tmp/peerlink-uploads/` on the VPS disk. For example:
```
/tmp/peerlink-uploads/c28d9c20-2754-41f3-ad15-60c4d8b251e7_photo.jpeg
```

**Step 3: Backend opens a dedicated port for this file**

This is the core mechanism of PeerLink. After saving the file, the backend asks the OS to assign a free port (e.g. 36323) and opens a `ServerSocket` on that port — essentially a mini file server just for this one file. It then waits in the background for someone to connect to that port.

**Step 4: Invite code is shown to the sender**

The backend returns the port number to the frontend: `{ "port": 36323 }`. The frontend displays this as the **invite code**. The sender copies it and shares it with the receiver (via chat, message, etc.).

```
  Sender's Browser       VPS
  ────────────────       ───────────────────
  Select file.jpg  ────► Save to disk
                         Open port 36323
                   ◄──── { "port": 36323 }
  Show code: 36323
```

---

### Phase 2 — Receiving a File

**Step 1: Receiver enters the invite code**

The receiver opens PeerLink, switches to the "Receive" tab, and enters the invite code (36323). The browser sends a download request to the VPS: `GET /api/download/36323`.

**Step 2: Backend connects to the file's port internally**

The Java backend receives this request and connects to `localhost:36323` — the mini file server that was opened in Phase 1. This is an internal connection on the VPS itself, not exposed to the outside world.

**Step 3: File is streamed to the receiver**

The file server sends the filename first, then the actual file data. The backend reads the filename, attaches it to the response so the browser knows what to call the downloaded file, and streams the file data to the receiver's browser.

**Step 4: Browser downloads the file**

The browser receives the file stream and automatically triggers a file download with the correct filename.

```
  Receiver's Browser     VPS                    Port 36323
  ──────────────────     ───────────────────    ──────────
  Enter code: 36323 ───► 
                         Connect to :36323 ───►
                                                Send filename
                                                Stream bytes
                         ◄─────────────────────
  ◄─── File downloaded
```

---

### Why a ServerSocket per file?

Each uploaded file gets its own port because the download request only carries a port number as the identifier. When the receiver enters code `36323`, the backend knows exactly which file to serve — the one listening on port 36323. No database, no session storage, no lookup table needed. The port itself is the key.

---

### Full End-to-End Flow

```
Sender                        VPS Backend                       Receiver
  │                               │                                │
  │──── POST /api/upload ────────►│                                │
  │                               │  1. Parse multipart request    │
  │                               │  2. Save file to /tmp/         │
  │                               │  3. Open ServerSocket(0)       │
  │                               │     OS assigns port 36323      │
  │                               │  4. Background thread waiting  │
  │◄──── { "port": 36323 } ───────│                                │
  │                               │                                │
  │  Sender shares code 36323 ────────────────────────────────────►│
  │                               │                                │
  │                               │◄──── GET /api/download/36323 ──│
  │                               │                                │
  │                               │  5. Connect to localhost:36323 │
  │                               │  6. Read filename header       │
  │                               │  7. Stream file bytes          │
  │                               │────── file stream ────────────►│
  │                               │                                │
  │                               │                     File saved ✓
```

---

## API Reference

### `POST /api/upload`
Uploads a file and returns an invite code.

| Property     | Value                        |
|--------------|------------------------------|
| Content-Type | `multipart/form-data`        |
| Body         | File data                    |
| Response     | `{ "port": 36323 }`          |

### `GET /api/download/{port}`
Downloads the file associated with the given port.

| Property  | Value                                              |
|-----------|----------------------------------------------------|
| Response  | File binary data with `Content-Disposition` header |

---

## Deployment (AWS Lightsail)

### Prerequisites

- Ubuntu VPS (2GB RAM recommended)
- Java 17
- Node.js 18
- Maven
- PM2
- Nginx

### Steps

```bash
# Clone the repository
git clone <repo-url>
cd PeerLink

# Build the backend
mvn clean package -q

# Build the frontend
cd ui && npm install && npm run build && cd ..

# Start backend with PM2
pm2 start --name peerlink-backend /usr/bin/java -- \
  -cp "target/peerlink-1.0-SNAPSHOT.jar:$(mvn dependency:build-classpath \
  -DincludeScope=runtime -Dmdep.outputFile=/dev/stdout -q)" p2p.App

# Start frontend with PM2
cd ui && pm2 start npm --name peerlink-frontend -- start && cd ..

pm2 save
```

### Nginx Configuration

```nginx
server {
    listen 80;
    server_name _;

    client_max_body_size 500M;
    proxy_read_timeout 300s;
    proxy_send_timeout 300s;

    location /api/ {
        proxy_pass http://localhost:8080/;
    }

    location / {
        proxy_pass http://localhost:3000;
    }
}
```

### Useful Commands

```bash
pm2 logs peerlink-backend      # View backend logs
pm2 restart peerlink-backend   # Restart backend
pm2 status                     # Check all process statuses
sudo systemctl reload nginx    # Reload Nginx
```

---

## Limitations

- **File size** — Reliable up to ~50MB. The entire file is loaded into RAM during upload, so very large files may fail
- **Concurrent transfers** — One file can only be downloaded by one receiver at a time
- **Session** — The invite code is valid as long as the backend is running or until the 5-minute timeout expires
- **Not true P2P** — Files are not transferred directly from sender to receiver; they go through the VPS