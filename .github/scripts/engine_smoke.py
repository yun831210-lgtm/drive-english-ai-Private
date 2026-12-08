"""휴대폰 AI 엔진(앱과 같은 sherpa-onnx 버전, 같은 설정)이 꺼지지 않고 동작하는지 서버에서 미리 확인한다.
각 단계는 별도 프로세스로 실행해서, 엔진이 프로세스를 끝내 버려도(exit) 어느 단계인지 알 수 있다."""
import json, subprocess, sys, time, os

A = sys.argv[1]  # app/src/main/assets/models
STEPS = ["kokoro", "supertonic", "whisper", "sensevoice", "vad"]

def kokoro():
    import sherpa_onnx, numpy as np
    d = f"{A}/kokoro-int8-multi-lang-v1_0"
    with open("/tmp/user-lexicon.txt", "w") as f:
        f.write("yunho ˈ j u n h O\nkim k ˈ i m\n")
    cfg = sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
        kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(model=f"{d}/model.int8.onnx", voices=f"{d}/voices.bin", tokens=f"{d}/tokens.txt",
            lexicon=f"/tmp/user-lexicon.txt,{d}/lexicon-us-en.txt", lang="en-us"), num_threads=4))
    assert cfg.validate()
    t0 = time.time(); tts = sherpa_onnx.OfflineTts(cfg); print("load", round(time.time() - t0, 2), "s")
    for sid in [3, 18, 1, 17, 2, 16, 9]:
        for text in ["Hi Yunho! How are you doing today?", "Mister Kim, your room is on the seventh floor. Breakfast starts at seven thirty A M.",
                     "Could I get an iced americano, please?"]:
            g = sherpa_onnx.GenerationConfig(); g.sid = sid; g.speed = 0.89; g.silence_scale = 0.25
            t0 = time.time(); a = tts.generate(text, g)
            assert len(a.samples) > 1000, ("no audio", sid, text)
            print("sid", sid, "ok", round(len(a.samples) / a.sample_rate, 2), "s audio in", round(time.time() - t0, 2), "s")
    np.save("/tmp/en.npy", np.array(a.samples, dtype=np.float32)); json.dump({"sr": a.sample_rate}, open("/tmp/en.json", "w"))

def supertonic():
    import sherpa_onnx, numpy as np
    d = f"{A}/supertonic-3-int8"
    cfg = sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(supertonic=sherpa_onnx.OfflineTtsSupertonicModelConfig(
        duration_predictor=f"{d}/duration_predictor.int8.onnx", text_encoder=f"{d}/text_encoder.int8.onnx",
        vector_estimator=f"{d}/vector_estimator.int8.onnx", vocoder=f"{d}/vocoder.int8.onnx", tts_json=f"{d}/tts.json",
        unicode_indexer=f"{d}/unicode_indexer.bin", voice_style=f"{d}/voice.bin"), num_threads=4))
    assert cfg.validate()
    t0 = time.time(); tts = sherpa_onnx.OfflineTts(cfg); print("load", round(time.time() - t0, 2), "s")
    for sid in [0, 5]:
        for text in ["안녕하세요, 윤호님. 오늘은 공항에서 쓰는 표현을 배워 볼게요.", "따라 해 보세요.", "'Excuse me'는 다른 사람에게 말을 걸 때 써요. 3시 30분에 출발해요."]:
            g = sherpa_onnx.GenerationConfig(); g.sid = sid; g.speed = 1.05; g.num_steps = 6; g.extra = {"lang": "ko"}
            t0 = time.time(); a = tts.generate(text, g)
            assert len(a.samples) > 1000, ("no audio", sid, text)
            print("sid", sid, "ok", round(len(a.samples) / a.sample_rate, 2), "s audio in", round(time.time() - t0, 2), "s")

def whisper():
    import sherpa_onnx, numpy as np
    d = f"{A}/whisper-base"
    rec = sherpa_onnx.OfflineRecognizer.from_whisper(encoder=f"{d}/encoder.int8.onnx", decoder=f"{d}/decoder.int8.onnx", tokens=f"{d}/tokens.txt",
                                                    language="en", num_threads=4, tail_paddings=1000)
    x = np.load("/tmp/en.npy"); sr = json.load(open("/tmp/en.json"))["sr"]
    idx = (np.arange(int(len(x) * 16000 / sr)) * sr / 16000).astype(int); y = x[idx].astype(np.float32)
    for lang in ["en", ""]:
        s = rec.create_stream()
        if hasattr(s, "set_option"): s.set_option("language", lang)
        s.accept_waveform(16000, y); t0 = time.time(); rec.decode_stream(s)
        print("lang", repr(lang), "->", repr(s.result.text), "in", round(time.time() - t0, 2), "s")
    s = rec.create_stream(); s.accept_waveform(16000, np.zeros(16000, dtype=np.float32)); rec.decode_stream(s)
    print("silence ->", repr(s.result.text))

def _en16k():
    import numpy as np
    x = np.load("/tmp/en.npy"); sr = json.load(open("/tmp/en.json"))["sr"]
    idx = (np.arange(int(len(x) * 16000 / sr)) * sr / 16000).astype(int); return x[idx].astype(np.float32)

def sensevoice():
    import sherpa_onnx, numpy as np
    d = f"{A}/sense-voice-int8"
    rec = sherpa_onnx.OfflineRecognizer.from_sense_voice(model=f"{d}/model.int8.onnx", tokens=f"{d}/tokens.txt", language="", use_itn=True, num_threads=4)
    y = _en16k()
    s = rec.create_stream(); s.accept_waveform(16000, y); t0 = time.time(); rec.decode_stream(s)
    print("auto ->", repr(s.result.text), "in", round(time.time() - t0, 2), "s for", round(len(y) / 16000, 2), "s audio")
    s = rec.create_stream(); s.accept_waveform(16000, np.zeros(16000, dtype=np.float32)); rec.decode_stream(s)
    print("silence ->", repr(s.result.text))

def vad():
    import sherpa_onnx, numpy as np
    c = sherpa_onnx.VadModelConfig(); c.silero_vad.model = f"{A}/silero-vad/silero_vad.onnx"; c.silero_vad.window_size = 512; c.sample_rate = 16000
    v = sherpa_onnx.VoiceActivityDetector(c, buffer_size_in_seconds=30)
    y = np.concatenate([np.zeros(16000, dtype=np.float32), _en16k(), np.zeros(16000, dtype=np.float32)])
    for i in range(0, len(y) - 512, 512): v.accept_waveform(y[i:i + 512])
    v.flush(); n = 0
    while not v.empty(): seg = v.front; print("speech", round(seg.start / 16000, 2), "s,", round(len(seg.samples) / 16000, 2), "s long"); v.pop(); n += 1
    assert n > 0, "no speech found"

if len(sys.argv) > 2:
    globals()[sys.argv[2]](); sys.exit(0)
bad = 0
for step in STEPS:
    r = subprocess.run([sys.executable, __file__, A, step], capture_output=True, text=True)
    print(f"===== {step}: {'PASS' if r.returncode == 0 else 'FAIL (exit %d)' % r.returncode} =====")
    print(r.stdout[-3000:]); print(r.stderr[-3000:])
    bad += r.returncode != 0
sys.exit(1 if bad else 0)
