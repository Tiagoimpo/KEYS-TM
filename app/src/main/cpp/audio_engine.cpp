#include <jni.h>
#include <oboe/Oboe.h>

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <memory>

namespace {
constexpr int kParts = 8;
constexpr int kPolyphonyPerPart = 16;
constexpr int kMidiNotes = 128;
constexpr float kPi = 3.14159265358979323846f;

struct Voice {
    std::atomic<float> frequency{0.0f};
    std::atomic<bool> gate{false};
    std::atomic<int> noteId{-1};
    std::atomic<float> velocity{1.0f};
    std::atomic<bool> sustained{false};
    std::atomic<float> pressure{0.0f};
    float phase = 0.0f;
    float envelope = 0.0f;
};

class AudioEngine final : public oboe::AudioStreamDataCallback,
                          public oboe::AudioStreamErrorCallback {
public:
    AudioEngine() {
        for (auto& volume : partVolumes_) volume.store(0.8f);
        for (auto& pan : partPans_) pan.store(0.0f);
        for (auto& waveform : partWaveforms_) waveform.store(0);
        for (auto& sustain : partSustain_) sustain.store(false);
        for (auto& pitch : partPitchRatio_) pitch.store(1.0f);
        for (auto& modulation : partModulation_) modulation.store(0.0f);
        for (auto& pressure : partPressure_) pressure.store(0.0f);
        masterVolume_.store(0.85f);
    }

    bool start() {
        oboe::Result result = openStream(oboe::SharingMode::Exclusive);
        if (result != oboe::Result::OK || !stream_) {
            if (stream_) {
                stream_->close();
                stream_.reset();
            }
            result = openStream(oboe::SharingMode::Shared);
        }
        if (result != oboe::Result::OK || !stream_) return false;
        sampleRate_ = static_cast<float>(stream_->getSampleRate());
        if (sampleRate_ <= 0.0f) {
            stream_->close();
            stream_.reset();
            return false;
        }
        attackStep_ = 1.0f / (sampleRate_ * 0.008f);
        releaseStep_ = 1.0f / (sampleRate_ * 0.16f);

        if (stream_->requestStart() != oboe::Result::OK) {
            stream_->close();
            stream_.reset();
            return false;
        }
        return true;
    }

    void shutdown() {
        if (stream_) {
            stream_->requestStop();
            stream_->close();
            stream_.reset();
        }
    }

    void setPartVolume(int part, float value) {
        if (validPart(part)) partVolumes_[part].store(clamp01(value), std::memory_order_relaxed);
    }

    void setPartPan(int part, float value) {
        if (validPart(part)) partPans_[part].store(std::clamp(value, -1.0f, 1.0f), std::memory_order_relaxed);
    }

    void setPartWaveform(int part, int waveform) {
        if (validPart(part)) partWaveforms_[part].store(std::clamp(waveform, 0, 3), std::memory_order_relaxed);
    }

    void setMasterVolume(float value) {
        masterVolume_.store(clamp01(value), std::memory_order_relaxed);
    }

    void setPartSustain(int part, bool enabled) {
        if (!validPart(part)) return;
        partSustain_[part].store(enabled, std::memory_order_release);
        if (!enabled) {
            for (auto& voice : voices_[part]) {
                if (voice.sustained.exchange(false, std::memory_order_acq_rel)) {
                    voice.gate.store(false, std::memory_order_release);
                }
            }
        }
    }

    void setPartPitchBend(int part, float normalized) {
        if (!validPart(part)) return;
        const float semitones = std::clamp(normalized, -1.0f, 1.0f) * 2.0f;
        partPitchRatio_[part].store(std::pow(2.0f, semitones / 12.0f), std::memory_order_relaxed);
    }

    void setPartModulation(int part, float normalized) {
        if (validPart(part)) partModulation_[part].store(clamp01(normalized), std::memory_order_relaxed);
    }

    void setPartPressure(int part, float normalized) {
        if (validPart(part)) partPressure_[part].store(clamp01(normalized), std::memory_order_relaxed);
    }

    void setNotePressure(int part, int noteId, float normalized) {
        if (!validPart(part) || noteId < 0 || noteId >= kMidiNotes) return;
        for (auto& voice : voices_[part]) {
            if (voice.noteId.load(std::memory_order_relaxed) == noteId) {
                voice.pressure.store(clamp01(normalized), std::memory_order_relaxed);
                return;
            }
        }
    }

    void noteOn(int part, int noteId, float frequency, float velocity) {
        if (!validPart(part) || noteId < 0 || noteId >= kMidiNotes) return;

        Voice* selected = nullptr;
        Voice* freeVoice = nullptr;
        Voice* releasingVoice = nullptr;
        for (auto& voice : voices_[part]) {
            if (voice.noteId.load(std::memory_order_relaxed) == noteId) {
                selected = &voice;
                break;
            }
            const float currentFrequency = voice.frequency.load(std::memory_order_relaxed);
            if (currentFrequency <= 0.0f && !freeVoice) freeVoice = &voice;
            if (!voice.gate.load(std::memory_order_relaxed) && !releasingVoice) releasingVoice = &voice;
        }

        if (!selected) selected = freeVoice ? freeVoice : (releasingVoice ? releasingVoice : &voices_[part][0]);
        selected->noteId.store(noteId, std::memory_order_relaxed);
        selected->frequency.store(std::clamp(frequency, 20.0f, 4000.0f), std::memory_order_relaxed);
        selected->velocity.store(std::clamp(velocity, 0.0f, 1.0f), std::memory_order_relaxed);
        selected->sustained.store(false, std::memory_order_relaxed);
        selected->pressure.store(0.0f, std::memory_order_relaxed);
        selected->gate.store(true, std::memory_order_release);
    }

    void noteOff(int part, int noteId) {
        if (!validPart(part) || noteId < 0 || noteId >= kMidiNotes) return;
        for (auto& voice : voices_[part]) {
            if (voice.noteId.load(std::memory_order_relaxed) == noteId) {
                if (partSustain_[part].load(std::memory_order_acquire)) {
                    voice.sustained.store(true, std::memory_order_release);
                } else {
                    voice.gate.store(false, std::memory_order_release);
                }
                return;
            }
        }
    }

    void stopPart(int part) {
        if (!validPart(part)) return;
        partSustain_[part].store(false, std::memory_order_relaxed);
        for (auto& voice : voices_[part]) {
            voice.sustained.store(false, std::memory_order_relaxed);
            voice.gate.store(false, std::memory_order_release);
        }
    }

    void stopAll() {
        for (auto& sustain : partSustain_) sustain.store(false, std::memory_order_relaxed);
        for (auto& part : voices_) {
            for (auto& voice : part) {
                voice.sustained.store(false, std::memory_order_relaxed);
                voice.gate.store(false, std::memory_order_release);
            }
        }
    }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream*, void* audioData,
                                           int32_t numFrames) override {
        auto* output = static_cast<float*>(audioData);
        if (!output || numFrames <= 0) return oboe::DataCallbackResult::Continue;

        const float master = masterVolume_.load(std::memory_order_relaxed);
        for (int32_t frame = 0; frame < numFrames; ++frame) {
            float left = 0.0f;
            float right = 0.0f;

            for (int part = 0; part < kParts; ++part) {
                const float partGain = partVolumes_[part].load(std::memory_order_relaxed);
                const float pan = partPans_[part].load(std::memory_order_relaxed);
                const int waveform = partWaveforms_[part].load(std::memory_order_relaxed);
                const float pitchRatio = partPitchRatio_[part].load(std::memory_order_relaxed);
                const float partModulation = std::max(
                    partModulation_[part].load(std::memory_order_relaxed),
                    partPressure_[part].load(std::memory_order_relaxed) * 0.75f);
                const float vibrato = std::sin(modulationPhase_[part]) * modulation * 0.012f;
                modulationPhase_[part] += (2.0f * kPi * 5.0f) / sampleRate_;
                if (modulationPhase_[part] >= 2.0f * kPi) modulationPhase_[part] -= 2.0f * kPi;
                const float leftPan = std::sqrt((1.0f - pan) * 0.5f);
                const float rightPan = std::sqrt((1.0f + pan) * 0.5f);
                float partSample = 0.0f;
                int activeVoices = 0;

                for (auto& voice : voices_[part]) {
                    const bool gate = voice.gate.load(std::memory_order_acquire);
                    const float hz = voice.frequency.load(std::memory_order_relaxed);
                    if (hz <= 0.0f && voice.envelope <= 0.0001f) continue;

                    if (gate) voice.envelope = std::min(1.0f, voice.envelope + attackStep_);
                    else if (voice.envelope > 0.0f) voice.envelope = std::max(0.0f, voice.envelope - releaseStep_);

                    if (voice.envelope <= 0.0001f && !gate) {
                        voice.envelope = 0.0f;
                        voice.frequency.store(0.0f, std::memory_order_relaxed);
                        voice.phase = 0.0f;
                        continue;
                    }

                    if (hz > 0.0f && voice.envelope > 0.0001f) {
                        ++activeVoices;
                        const float phase = voice.phase / (2.0f * kPi);
                        float wave = std::sin(voice.phase);
                        if (waveform == 1) wave = 2.0f * phase - 1.0f;
                        else if (waveform == 2) wave = phase < 0.5f ? 1.0f : -1.0f;
                        else if (waveform == 3) wave = 1.0f - 4.0f * std::fabs(phase - 0.5f);
                        const float velocity = voice.velocity.load(std::memory_order_relaxed);
                        const float noteModulation = std::max(partModulation,
                            voice.pressure.load(std::memory_order_relaxed) * 0.75f);
                        const float noteVibrato = std::sin(modulationPhase_[part]) * noteModulation * 0.012f;
                        partSample += wave * voice.envelope * velocity;
                        voice.phase += (2.0f * kPi * hz * pitchRatio * (1.0f + noteVibrato)) / sampleRate_;
                        if (voice.phase >= 2.0f * kPi) voice.phase -= 2.0f * kPi;
                    }
                }

                const float polyphonyGain = activeVoices > 0
                    ? 0.75f / std::sqrt(static_cast<float>(activeVoices))
                    : 0.0f;
                partSample *= partGain * polyphonyGain;
                left += partSample * leftPan;
                right += partSample * rightPan;
            }

            output[frame * 2] = std::tanh(left * master);
            output[frame * 2 + 1] = std::tanh(right * master);
        }
        return oboe::DataCallbackResult::Continue;
    }

    void onErrorAfterClose(oboe::AudioStream*, oboe::Result) override {}

private:
    oboe::Result openStream(oboe::SharingMode sharingMode) {
        oboe::AudioStreamBuilder builder;
        builder.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(sharingMode)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Stereo)
            ->setSampleRate(oboe::kUnspecified)
            ->setDataCallback(this)
            ->setErrorCallback(this);
        return builder.openStream(stream_);
    }

    static bool validPart(int part) { return part >= 0 && part < kParts; }
    static float clamp01(float value) { return std::clamp(value, 0.0f, 1.0f); }

    std::array<std::array<Voice, kPolyphonyPerPart>, kParts> voices_{};
    std::array<std::atomic<float>, kParts> partVolumes_{};
    std::array<std::atomic<float>, kParts> partPans_{};
    std::array<std::atomic<int>, kParts> partWaveforms_{};
    std::array<std::atomic<bool>, kParts> partSustain_{};
    std::array<std::atomic<float>, kParts> partPitchRatio_{};
    std::array<std::atomic<float>, kParts> partModulation_{};
    std::array<std::atomic<float>, kParts> partPressure_{};
    std::array<float, kParts> modulationPhase_{};
    std::atomic<float> masterVolume_{0.85f};
    std::shared_ptr<oboe::AudioStream> stream_;
    float sampleRate_ = 48000.0f;
    float attackStep_ = 1.0f / (48000.0f * 0.008f);
    float releaseStep_ = 1.0f / (48000.0f * 0.16f);
};
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeCreate(JNIEnv*, jobject) {
    return reinterpret_cast<jlong>(new AudioEngine());
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeStart(JNIEnv*, jobject, jlong handle) {
    auto* engine = reinterpret_cast<AudioEngine*>(handle);
    return engine && engine->start() ? JNI_TRUE : JNI_FALSE;
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeDestroy(JNIEnv*, jobject, jlong handle) {
    auto* engine = reinterpret_cast<AudioEngine*>(handle);
    if (engine) { engine->shutdown(); delete engine; }
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeSetPartVolume(JNIEnv*, jobject, jlong handle, jint part, jfloat value) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->setPartVolume(part, value);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeSetPartPan(JNIEnv*, jobject, jlong handle, jint part, jfloat value) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->setPartPan(part, value);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeSetPartWaveform(JNIEnv*, jobject, jlong handle, jint part, jint waveform) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->setPartWaveform(part, waveform);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeSetMasterVolume(JNIEnv*, jobject, jlong handle, jfloat value) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->setMasterVolume(value);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeSetPartSustain(JNIEnv*, jobject, jlong handle, jint part, jboolean enabled) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->setPartSustain(part, enabled == JNI_TRUE);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeSetPartPitchBend(JNIEnv*, jobject, jlong handle, jint part, jfloat value) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->setPartPitchBend(part, value);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeSetPartModulation(JNIEnv*, jobject, jlong handle, jint part, jfloat value) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->setPartModulation(part, value);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeSetPartPressure(JNIEnv*, jobject, jlong handle, jint part, jfloat value) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->setPartPressure(part, value);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeSetNotePressure(JNIEnv*, jobject, jlong handle, jint part, jint noteId, jfloat value) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->setNotePressure(part, noteId, value);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeNoteOn(JNIEnv*, jobject, jlong handle, jint part, jint noteId, jfloat frequency, jfloat velocity) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->noteOn(part, noteId, frequency, velocity);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeNoteOff(JNIEnv*, jobject, jlong handle, jint part, jint noteId) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->noteOff(part, noteId);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeStopPart(JNIEnv*, jobject, jlong handle, jint part) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->stopPart(part);
}
extern "C" JNIEXPORT void JNICALL
Java_com_tiagomaia_keystm_AudioEngine_nativeStopAll(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = reinterpret_cast<AudioEngine*>(handle)) engine->stopAll();
}
