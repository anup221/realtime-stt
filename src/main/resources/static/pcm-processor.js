class PcmDownsampleProcessor extends AudioWorkletProcessor {
    constructor() {
        super();
        this.targetSampleRate = 16000;
        this.buffer = [];
        this.chunkSize = 1280; // 80ms at 16kHz for lower latency
        this.phase = 0;
        this.lastSample = 0;
        this.lastRms = 0;

        this.port.onmessage = (event) => {
            if (event.data === 'flush') {
                this.emitBufferedSamples(true);
            }
        };
    }

    process(inputs) {
        const input = inputs[0];
        if (!input || !input[0] || input[0].length === 0) {
            return true;
        }

        const samples = input[0];
        let sumSq = 0;
        for (let i = 0; i < samples.length; i++) {
            sumSq += samples[i] * samples[i];
        }
        this.lastRms = Math.sqrt(sumSq / samples.length);

        const ratio = sampleRate / this.targetSampleRate;
        if (Math.abs(ratio - 1) < 0.01) {
            for (let i = 0; i < samples.length; i++) {
                this.buffer.push(samples[i]);
            }
        } else {
            // 3-tap low-pass anti-aliasing prefilter + continuous-phase linear resampling
            let pos = this.phase;
            while (pos < samples.length) {
                const idx = Math.floor(pos);
                const frac = pos - idx;
                const s0 = this.filteredSample(samples, idx);
                const s1 = this.filteredSample(samples, Math.min(samples.length - 1, idx + 1));
                this.buffer.push(s0 + (s1 - s0) * frac);
                pos += ratio;
            }
            this.phase = pos - samples.length;
        }

        this.lastSample = samples[samples.length - 1];
        this.emitBufferedSamples(false);
        return true;
    }

    filteredSample(samples, idx) {
        const prev = idx > 0 ? samples[idx - 1] : this.lastSample;
        const curr = samples[idx];
        const next = idx + 1 < samples.length ? samples[idx + 1] : curr;
        return 0.25 * prev + 0.5 * curr + 0.25 * next;
    }

    emitBufferedSamples(flushAll) {
        while (this.buffer.length >= this.chunkSize || (flushAll && this.buffer.length > 0)) {
            const count = flushAll ? this.buffer.length : this.chunkSize;
            const slice = this.buffer.splice(0, count);
            const pcm16 = new Int16Array(slice.length);
            for (let i = 0; i < slice.length; i++) {
                const clamped = Math.max(-1, Math.min(1, slice[i]));
                pcm16[i] = clamped < 0 ? clamped * 0x8000 : clamped * 0x7fff;
            }
            this.port.postMessage({ pcmBuffer: pcm16.buffer, rms: this.lastRms }, [pcm16.buffer]);
            if (flushAll) {
                break;
            }
        }
    }
}

registerProcessor('pcm-downsample-processor', PcmDownsampleProcessor);
