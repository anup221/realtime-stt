# Procucev Real-Time Multilingual Speech-to-Text

A real-time multilingual Speech-to-Text (Hindi + English / Hinglish) web application built with **Java 25**, **Spring Boot 3.4**, **WebSockets**, **PostgreSQL**, and the **Gemini Live API**, featuring a full CRUD transcription history dashboard and built-in Text-to-Speech (TTS) playback.

## Architecture

- **Frontend (`src/main/resources/static`)**: Captures microphone audio via `AudioWorklet` (`16 kHz`, `16-bit PCM mono`), streams binary frames over WebSocket `/ws/transcribe`, displays live transcripts in real time, and provides a full CRUD dashboard + browser Web Speech API TTS (`hi-IN` / `en-IN`).
- **Backend (`Spring Boot`)**:
  - `TranscribeWebSocketHandler` + `GeminiLiveSession`: Proxies browser PCM audio to Google's `BidiGenerateContent` Live WebSocket (`input_audio_transcription`) without exposing `GEMINI_API_KEY` to the browser, and automatically persists completed sessions into PostgreSQL.
  - `TranscriptionController` (`/api/transcriptions`): REST CRUD API with search (`?q=`), Jakarta Validation, and centralized error handling.
- **Database (`PostgreSQL 16`)**: Persists transcriptions locally via Docker Compose or in the cloud via Neon / Supabase / Render Postgres.

## Local Setup

### 1. Start PostgreSQL with Docker Compose
```powershell
docker compose up -d
```

### 2. Set Environment Variables
Copy `.env.example` values into your shell or IDE run configuration:
```powershell
$env:GEMINI_API_KEY="your_google_ai_studio_api_key"
```

### 3. Run the Application
```powershell
.\mvnw.cmd spring-boot:run
```
Open `http://localhost:8080` in Chrome/Edge and allow microphone access.

## API Endpoints

| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/api/health` | Server and Gemini configuration status |
| `GET` | `/api/transcriptions?q=...` | List or search saved transcriptions |
| `GET` | `/api/transcriptions/{id}` | Fetch a single transcription |
| `POST` | `/api/transcriptions` | Create a transcription record |
| `PUT` | `/api/transcriptions/{id}` | Update title, languages, or content |
| `DELETE` | `/api/transcriptions/{id}` | Delete a transcription |
| `WS` | `/ws/transcribe` | Real-time 16 kHz PCM audio & transcript stream |

## Running Tests
```powershell
.\mvnw.cmd test
```

## Cloud Deployment (Render / Railway / Koyeb + Neon Postgres)
1. Provision a free PostgreSQL database on **Neon** or **Supabase** and grab the JDBC connection string (`jdbc:postgresql://<host>:5432/<db>?sslmode=require`).
2. Deploy this repository using the included `Dockerfile`.
3. Set environment variables on the host: `DB_URL`, `DB_USER`, `DB_PASSWORD`, `GEMINI_API_KEY`, `GEMINI_MODEL`, and `PORT=8080`.
4. Access the deployed `https://` URL (required by browsers for microphone capture).
