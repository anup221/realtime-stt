const healthBadge = document.getElementById('healthBadge');
const recordBtn = document.getElementById('recordBtn');
const recordBtnText = document.getElementById('recordBtnText');
const wsState = document.getElementById('wsState');
const timerLabel = document.getElementById('timerLabel');
const micMeter = document.getElementById('micMeter');
const sessionTitleInput = document.getElementById('sessionTitle');
const languageSelect = document.getElementById('languageSelect');
const liveTranscript = document.getElementById('liveTranscript');
const speakLiveBtn = document.getElementById('speakLiveBtn');
const copyLiveBtn = document.getElementById('copyLiveBtn');
const saveManualBtn = document.getElementById('saveManualBtn');
const clearLiveBtn = document.getElementById('clearLiveBtn');

const searchInput = document.getElementById('searchInput');
const refreshBtn = document.getElementById('refreshBtn');
const newNoteBtn = document.getElementById('newNoteBtn');
const historyList = document.getElementById('historyList');

const editModal = document.getElementById('editModal');
const modalTitle = document.getElementById('modalTitle');
const editForm = document.getElementById('editForm');
const editId = document.getElementById('editId');
const editTitle = document.getElementById('editTitle');
const editLanguages = document.getElementById('editLanguages');
const editContent = document.getElementById('editContent');
const closeModalBtn = document.getElementById('closeModalBtn');
const cancelModalBtn = document.getElementById('cancelModalBtn');
const toastContainer = document.getElementById('toastContainer');

let isRecording = false;
let ws = null;
let audioContext = null;
let mediaStream = null;
let workletNode = null;
let timerInterval = null;
let recordingStartedAt = 0;
let searchTimer = null;

function showToast(message, isError = false) {
    const el = document.createElement('div');
    el.className = `toast ${isError ? 'toast-error' : ''}`;
    el.textContent = message;
    toastContainer.appendChild(el);
    setTimeout(() => el.remove(), 3800);
}

function formatDuration(seconds) {
    const mins = String(Math.floor(seconds / 60)).padStart(2, '0');
    const secs = String(seconds % 60).padStart(2, '0');
    return `${mins}:${secs}`;
}

function speakText(text) {
    if (!('speechSynthesis' in window)) {
        showToast('Text-to-Speech is not supported in this browser.', true);
        return;
    }
    const clean = (text || '').trim();
    if (!clean) {
        showToast('Nothing to read aloud.', true);
        return;
    }
    window.speechSynthesis.cancel();
    const utterance = new SpeechSynthesisUtterance(clean);
    const hasDevanagari = /[\u0900-\u097F]/.test(clean);
    utterance.lang = hasDevanagari ? 'hi-IN' : 'en-IN';
    utterance.rate = 1.0;
    window.speechSynthesis.speak(utterance);
}

async function copyText(text) {
    const clean = (text || '').trim();
    if (!clean) {
        showToast('Nothing to copy.', true);
        return;
    }
    try {
        await navigator.clipboard.writeText(clean);
        showToast('Copied to clipboard.');
    } catch {
        showToast('Clipboard permission denied.', true);
    }
}

async function checkHealth() {
    try {
        const res = await fetch('/api/health');
        const data = await res.json();
        if (data.geminiConfigured) {
            healthBadge.textContent = `Gemini Live Ready (${data.model})`;
            healthBadge.className = 'badge badge-ok';
        } else {
            healthBadge.textContent = 'Set GEMINI_API_KEY for Live Mic';
            healthBadge.className = 'badge badge-warn';
        }
    } catch {
        healthBadge.textContent = 'Backend Unreachable';
        healthBadge.className = 'badge badge-warn';
    }
}

async function fetchTranscriptions(query = '') {
    try {
        const url = query ? `/api/transcriptions?q=${encodeURIComponent(query)}` : '/api/transcriptions';
        const res = await fetch(url);
        if (!res.ok) throw new Error('Failed to load transcriptions');
        const items = await res.json();
        renderHistory(items);
    } catch (err) {
        historyList.innerHTML = `<p class="empty-state">Error loading history: ${err.message}</p>`;
    }
}

function renderHistory(items) {
    if (!items.length) {
        historyList.innerHTML = '<p class="empty-state">No transcriptions saved yet. Record speech or add a new entry.</p>';
        return;
    }

    historyList.innerHTML = '';
    items.forEach(item => {
        const card = document.createElement('article');
        card.className = 'history-item';

        const created = item.createdAt ? new Date(item.createdAt).toLocaleString() : '';

        card.innerHTML = `
            <div class="history-item-head">
                <h3 class="history-title"></h3>
                <span class="badge badge-muted">${item.source === 'LIVE_MIC' ? 'Live Mic' : 'Manual'}</span>
            </div>
            <div class="history-meta">
                <span>🌐 ${escapeHtml(item.languages || 'Hindi + English')}</span>
                <span>⏱️ ${formatDuration(item.durationSeconds || 0)}</span>
                <span>🕒 ${escapeHtml(created)}</span>
            </div>
            <p class="history-content"></p>
            <div class="history-actions">
                <button class="btn btn-secondary btn-sm tts-btn" type="button">🔊 Listen (TTS)</button>
                <button class="btn btn-secondary btn-sm copy-btn" type="button">📋 Copy</button>
                <button class="btn btn-secondary btn-sm edit-btn" type="button">✏️ Edit</button>
                <button class="btn btn-ghost btn-sm delete-btn" type="button">🗑️ Delete</button>
            </div>
        `;

        card.querySelector('.history-title').textContent = item.title;
        card.querySelector('.history-content').textContent = item.content;

        card.querySelector('.tts-btn').addEventListener('click', () => speakText(item.content));
        card.querySelector('.copy-btn').addEventListener('click', () => copyText(item.content));
        card.querySelector('.edit-btn').addEventListener('click', () => openModal(item));
        card.querySelector('.delete-btn').addEventListener('click', () => deleteTranscription(item.id));

        historyList.appendChild(card);
    });
}

function escapeHtml(str) {
    return String(str)
        .replaceAll('&', '&amp;')
        .replaceAll('<', '&lt;')
        .replaceAll('>', '&gt;')
        .replaceAll('"', '&quot;');
}

function openModal(item = null) {
    if (item) {
        modalTitle.textContent = 'Edit Transcription';
        editId.value = item.id;
        editTitle.value = item.title || '';
        editLanguages.value = item.languages || 'Hindi + English';
        editContent.value = item.content || '';
    } else {
        modalTitle.textContent = 'New Transcription Entry';
        editId.value = '';
        editTitle.value = '';
        editLanguages.value = languageSelect.value;
        editContent.value = '';
    }
    editModal.classList.remove('hidden');
}

function closeModal() {
    editModal.classList.add('hidden');
}

async function deleteTranscription(id) {
    if (!confirm('Delete this transcription permanently?')) return;
    try {
        const res = await fetch(`/api/transcriptions/${id}`, { method: 'DELETE' });
        if (!res.ok) throw new Error('Delete failed');
        showToast('Transcription deleted.');
        fetchTranscriptions(searchInput.value.trim());
    } catch (err) {
        showToast(err.message, true);
    }
}

async function saveManualTranscript() {
    const content = liveTranscript.value.trim();
    if (!content) {
        showToast('Transcript text is empty.', true);
        return;
    }
    const elapsed = recordingStartedAt > 0 ? Math.floor((Date.now() - recordingStartedAt) / 1000) : 0;

    try {
        const res = await fetch('/api/transcriptions', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                title: sessionTitleInput.value.trim(),
                content,
                languages: languageSelect.value,
                durationSeconds: elapsed
            })
        });
        if (!res.ok) throw new Error('Failed to save transcript');
        showToast('Transcript saved to PostgreSQL.');
        fetchTranscriptions(searchInput.value.trim());
    } catch (err) {
        showToast(err.message, true);
    }
}

async function startRecording() {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        showToast('Microphone capture requires HTTPS or localhost.', true);
        return;
    }

    try {
        wsState.textContent = 'Connecting...';
        const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
        ws = new WebSocket(`${protocol}//${window.location.host}/ws/transcribe`);
        ws.binaryType = 'arraybuffer';

        ws.onopen = async () => {
            ws.send(JSON.stringify({
                type: 'start',
                title: sessionTitleInput.value.trim(),
                languages: languageSelect.value
            }));

            try {
                mediaStream = await navigator.mediaDevices.getUserMedia({
                    audio: {
                        channelCount: 1,
                        echoCancellation: true,
                        noiseSuppression: true,
                        autoGainControl: true
                    }
                });

                try {
                    audioContext = new AudioContext({ sampleRate: 16000 });
                } catch {
                    audioContext = new AudioContext();
                }
                await audioContext.audioWorklet.addModule('/pcm-processor.js');
                const source = audioContext.createMediaStreamSource(mediaStream);
                workletNode = new AudioWorkletNode(audioContext, 'pcm-downsample-processor');

                workletNode.port.onmessage = (event) => {
                    const { pcmBuffer, rms } = event.data;
                    const level = Math.min(100, Math.round(rms * 350));
                    micMeter.style.width = `${level}%`;
                    if (ws && ws.readyState === WebSocket.OPEN) {
                        ws.send(pcmBuffer);
                    }
                };

                source.connect(workletNode);
                const silentGain = audioContext.createGain();
                silentGain.gain.value = 0;
                workletNode.connect(silentGain);
                silentGain.connect(audioContext.destination);

                isRecording = true;
                recordingStartedAt = Date.now();
                liveTranscript.value = '';
                recordBtn.classList.add('recording-active');
                recordBtnText.textContent = 'Stop & Save';
                wsState.textContent = 'Streaming audio...';

                timerInterval = setInterval(() => {
                    const sec = Math.floor((Date.now() - recordingStartedAt) / 1000);
                    timerLabel.textContent = formatDuration(sec);
                }, 500);
            } catch (micErr) {
                showToast(`Microphone error: ${micErr.message}`, true);
                cleanupAudioAndSocket();
            }
        };

        ws.onmessage = (event) => {
            const msg = JSON.parse(event.data);
            if (msg.type === 'ready') {
                wsState.textContent = 'Live (Listening)';
            } else if (msg.type === 'transcript') {
                liveTranscript.value = msg.fullText || (liveTranscript.value + msg.chunk);
                liveTranscript.scrollTop = liveTranscript.scrollHeight;
            } else if (msg.type === 'saved') {
                showToast('Live transcription saved to PostgreSQL!');
                fetchTranscriptions(searchInput.value.trim());
                cleanupSocket();
            } else if (msg.type === 'stopped') {
                showToast(msg.message || 'Recording stopped.');
                cleanupSocket();
            } else if (msg.type === 'error') {
                showToast(msg.message || 'Transcription error', true);
                wsState.textContent = 'Error';
                stopRecording(false);
            }
        };

        ws.onerror = () => {
            showToast('WebSocket connection error.', true);
            stopRecording(false);
        };

        ws.onclose = () => {
            if (isRecording) {
                cleanupAudio();
                resetRecordingUi();
            }
        };
    } catch (err) {
        showToast(`Unable to start recording: ${err.message}`, true);
        cleanupAudioAndSocket();
    }
}

function stopRecording(sendStopSignal = true) {
    if (workletNode) {
        try {
            workletNode.port.postMessage('flush');
        } catch {}
    }

    isRecording = false;
    recordBtn.disabled = sendStopSignal;
    recordBtn.classList.remove('recording-active');
    recordBtnText.textContent = sendStopSignal ? 'Finalizing...' : 'Start Live Recording';

    setTimeout(() => {
        cleanupAudio();
        if (sendStopSignal && ws && ws.readyState === WebSocket.OPEN) {
            wsState.textContent = 'Flushing & Saving...';
            ws.send(JSON.stringify({
                type: 'stop',
                title: sessionTitleInput.value.trim(),
                languages: languageSelect.value,
                fallbackText: liveTranscript.value.trim()
            }));
        } else {
            recordBtn.disabled = false;
            cleanupSocket();
        }
    }, sendStopSignal ? 50 : 0);
}

function cleanupAudio() {
    if (timerInterval) {
        clearInterval(timerInterval);
        timerInterval = null;
    }
    if (workletNode) {
        workletNode.disconnect();
        workletNode = null;
    }
    if (audioContext) {
        audioContext.close().catch(() => {});
        audioContext = null;
    }
    if (mediaStream) {
        mediaStream.getTracks().forEach(t => t.stop());
        mediaStream = null;
    }
    micMeter.style.width = '0%';
}

function resetRecordingUi() {
    isRecording = false;
    recordBtn.disabled = false;
    recordBtn.classList.remove('recording-active');
    recordBtnText.textContent = 'Start Live Recording';
}

function cleanupSocket() {
    if (ws) {
        try {
            ws.close();
        } catch {}
        ws = null;
    }
    recordBtn.disabled = false;
    recordBtnText.textContent = 'Start Live Recording';
    wsState.textContent = 'Idle';
}

recordBtn.addEventListener('click', () => {
    if (isRecording) {
        stopRecording(true);
    } else {
        startRecording();
    }
});

speakLiveBtn.addEventListener('click', () => speakText(liveTranscript.value));
copyLiveBtn.addEventListener('click', () => copyText(liveTranscript.value));
saveManualBtn.addEventListener('click', saveManualTranscript);
clearLiveBtn.addEventListener('click', () => {
    liveTranscript.value = '';
    timerLabel.textContent = '00:00';
    recordingStartedAt = 0;
});

searchInput.addEventListener('input', () => {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => fetchTranscriptions(searchInput.value.trim()), 250);
});

refreshBtn.addEventListener('click', () => fetchTranscriptions(searchInput.value.trim()));
newNoteBtn.addEventListener('click', () => openModal(null));
closeModalBtn.addEventListener('click', closeModal);
cancelModalBtn.addEventListener('click', closeModal);

editForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    const id = editId.value;
    const payload = {
        title: editTitle.value.trim(),
        languages: editLanguages.value.trim() || 'Hindi + English',
        content: editContent.value.trim()
    };
    if (!payload.content) {
        showToast('Content cannot be blank.', true);
        return;
    }

    try {
        const res = await fetch(id ? `/api/transcriptions/${id}` : '/api/transcriptions', {
            method: id ? 'PUT' : 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(payload)
        });
        if (!res.ok) throw new Error('Save failed');
        closeModal();
        showToast(id ? 'Transcription updated.' : 'Transcription created.');
        fetchTranscriptions(searchInput.value.trim());
    } catch (err) {
        showToast(err.message, true);
    }
});

checkHealth();
fetchTranscriptions();
