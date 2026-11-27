"""Records the giant's songs: every word is spoken by her voice (BlueTTS), tuned to a note of the melody,
stretched to the beat, and mixed over a soft music-box + bass backing track.

Run inside the BlueTTS environment:
  ~/.giantfriend/BlueTTS/.venv/bin/python tools/make_songs.py
Writes ~/.giantfriend/songs/<voice>/<n>.wav.  All songs and lyrics here are original.
"""
import os
import sys

import librosa
import numpy as np
import soundfile as sf

HOME = os.path.expanduser("~/.giantfriend")
BLUE = os.path.join(HOME, "BlueTTS", "bluev3_onnx")
OUT = os.path.join(HOME, "songs")
SR = 44100
VOICES = sys.argv[1:] or ["noa", "maya", "tamar", "shira", "yael", "lily", "sara", "emma"]

os.chdir(os.path.join(HOME, "BlueTTS"))
from blue_onnx import BlueTTS  # noqa: E402


def hz(note):
    return librosa.note_to_hz(note)


# (word, note, beats)   - "-" = rest
SONGS = {
    1: dict(bpm=96, chords=["C", "C", "G", "G", "F", "F", "C", "C", "C", "C", "G", "G", "F", "G", "C", "C"], lyrics=[
        ("אני", "C4", 1), ("ענקית", "E4", 1), ("גדולה", "G4", 2),
        ("ואתה", "G4", 1), ("קטן", "A4", 1), ("קטן", "G4", 2),
        ("אני", "F4", 1), ("אחזיק", "F4", 1), ("אותך", "E4", 1), ("ביד", "E4", 1),
        ("ונטייל", "D4", 1), ("בכל", "D4", 1), ("מקום", "C4", 2),
        ("-", "C4", 2),
        ("לה", "E4", 1), ("לה", "G4", 1), ("לה", "C5", 2),
        ("אתה", "A4", 1), ("החבר", "G4", 1), ("שלי", "E4", 2),
        ("אני", "F4", 1), ("הכי", "E4", 1), ("אוהבת", "D4", 2),
        ("רק", "D4", 1), ("אותך", "G4", 1), ("בעולם", "C4", 2),
    ]),
    2: dict(bpm=100, chords=["F", "F", "C", "C", "F", "F", "C", "F", "F", "F", "C", "C", "F", "C", "F", "F"], lyrics=[
        ("תן", "F4", 1), ("לי", "A4", 1), ("עוגייה", "C5", 2),
        ("תן", "C5", 1), ("לי", "A4", 1), ("עוגייה", "G4", 2),
        ("אני", "A4", 1), ("אתן", "A4", 1), ("לך", "G4", 1), ("חיבוק", "F4", 1),
        ("ענק", "G4", 1), ("ענק", "A4", 1), ("ענק", "F4", 2),
        ("-", "F4", 2),
        ("פרח", "A4", 1), ("אדום", "C5", 1), ("ותפוח", "D5", 2),
        ("ועוד", "C5", 1), ("עוגייה", "A4", 1), ("אחת", "G4", 2),
        ("ואם", "A4", 1), ("לא", "A4", 1), ("תביא", "G4", 1), ("לי", "F4", 1),
        ("אני", "G4", 1), ("אשב", "E4", 1), ("עליך", "F4", 2),
    ]),
    3: dict(bpm=78, chords=["C", "Am", "F", "G", "C", "Am", "F", "C", "C", "Am", "F", "G", "C", "Am", "F", "C"], lyrics=[
        ("לילה", "E4", 2), ("טוב", "G4", 1), ("חבר", "E4", 1), ("קטן", "D4", 2),
        ("הכוכבים", "C4", 2), ("נדלקים", "D4", 2),
        ("אני", "E4", 1), ("שומרת", "G4", 1), ("עליך", "A4", 2),
        ("עד", "G4", 1), ("שהבוקר", "E4", 2), ("יגיע", "C4", 3),
        ("-", "C4", 2),
        ("תעצום", "E4", 2), ("עיניים", "D4", 2),
        ("אני", "C4", 1), ("פה", "D4", 1), ("לידך", "E4", 2),
        ("ענקית", "G4", 2), ("שאוהבת", "E4", 2),
        ("אותך", "D4", 2), ("לתמיד", "C4", 4),
    ]),
}

CHORDS = {"C": ["C3", "E3", "G3"], "F": ["F3", "A3", "C4"], "G": ["G3", "B3", "D4"], "Am": ["A2", "C3", "E3"]}


def music_box(freq, dur, vol):
    t = np.arange(int(dur * SR)) / SR
    env = np.exp(-t * 3.0) * np.minimum(1, t * 200)
    tone = np.sin(2 * np.pi * freq * t) + 0.3 * np.sin(4 * np.pi * freq * t) + 0.1 * np.sin(6 * np.pi * freq * t)
    return vol * env * tone


def tune(word_audio, sr, target_hz, seconds):
    """Shift a spoken word to the note, and stretch it to the note's length."""
    y = librosa.resample(word_audio, orig_sr=sr, target_sr=SR) if sr != SR else word_audio
    y, _ = librosa.effects.trim(y, top_db=35)
    if len(y) < 200:
        return np.zeros(int(seconds * SR))
    f0, voiced, _ = librosa.pyin(y, fmin=110, fmax=600, sr=SR, frame_length=2048)
    f0 = f0[voiced] if voiced is not None and voiced.any() else np.array([])
    if len(f0):
        steps = 12 * np.log2(target_hz / np.nanmedian(f0))
        steps = float(np.clip(steps, -10, 10))
        y = librosa.effects.pitch_shift(y, sr=SR, n_steps=steps)
    want = int(seconds * SR * 0.92)
    rate = float(np.clip(len(y) / max(want, 1), 0.45, 2.2))
    y = librosa.effects.time_stretch(y, rate=rate)
    y = y[:want]
    fade = min(800, len(y) // 4)
    if fade > 0:
        y[-fade:] *= np.linspace(1, 0, fade)
        y[:fade // 2] *= np.linspace(0, 1, fade // 2)
    out = np.zeros(int(seconds * SR))
    out[:len(y)] = y
    return out


def render(tts, song):
    beat = 60.0 / song["bpm"]
    total_beats = sum(b for _, _, b in song["lyrics"]) + 4
    track = np.zeros(int((total_beats + 2) * beat * SR))
    # backing: music box arpeggio + soft bass, one chord per 2 beats
    for i in range(int(total_beats // 2)):
        chord = CHORDS[song["chords"][i % len(song["chords"])]]
        start = int(i * 2 * beat * SR)
        for k, note in enumerate(chord + [chord[1]]):
            s = start + int(k * beat / 2 * SR)
            tone = music_box(hz(note) * 2, beat * 1.5, 0.07)
            track[s:s + len(tone)] += tone[:len(track) - s]
        bass = music_box(hz(chord[0]) / 2, beat * 2, 0.12)
        track[start:start + len(bass)] += bass[:len(track) - start]
    # voice
    pos = 2 * beat  # 2 beats of intro
    vocal = np.zeros_like(track)
    for word, note, beats in song["lyrics"]:
        dur = beats * beat
        if word != "-":
            samples, sr = tts.synthesize(word, lang="he")
            sung = tune(np.asarray(samples, dtype=np.float32), sr, hz(note), dur)
            s = int(pos * SR)
            vocal[s:s + len(sung)] += sung[:len(vocal) - s]
        pos += dur
    peak = np.max(np.abs(vocal)) or 1
    mix = track + vocal / peak * 0.8
    # little echo, so it sounds like singing in a big room
    d = int(0.18 * SR)
    mix[d:] += 0.25 * mix[:-d]
    return mix / (np.max(np.abs(mix)) or 1) * 0.9


for voice in VOICES:
    tts = BlueTTS(onnx_dir=os.path.join(BLUE, "onnx"), style_json=os.path.join(BLUE, "voices", voice + ".json"))
    os.makedirs(os.path.join(OUT, voice), exist_ok=True)
    for n, song in SONGS.items():
        path = os.path.join(OUT, voice, f"{n}.wav")
        sf.write(path, render(tts, song), SR)
        print("wrote", path, flush=True)
