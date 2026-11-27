"""The giant's human voice: a small server that keeps BlueTTS loaded so she can answer fast.

Runs inside ~/.giantfriend/BlueTTS (its uv environment). The mod starts it and talks over stdin/stdout:
  in : one line  "<voice>\t<text>"
  out: one line  "<path to wav>"  (or "ERR <message>")
"""
import contextlib
import os
import sys
import tempfile
import traceback

# the game reads our answers from stdout - everything else (library chatter) goes to stderr
OUT = sys.stdout
sys.stdout = sys.stderr

import soundfile as sf

HERE = os.path.dirname(os.path.abspath(__file__))
BLUE = os.path.join(HERE, "BlueTTS", "bluev3_onnx")
VOICES = ["noa", "maya", "tamar", "shira", "yael", "lily", "sara", "emma"]

os.chdir(os.path.join(HERE, "BlueTTS"))
from blue_onnx import BlueTTS  # noqa: E402

engines = {}


def engine(voice):
    if voice not in VOICES:
        voice = "noa"
    if voice not in engines:
        engines[voice] = BlueTTS(onnx_dir=os.path.join(BLUE, "onnx"), style_json=os.path.join(BLUE, "voices", voice + ".json"))
    return engines[voice]


engine("noa")  # warm up
print("READY", file=OUT, flush=True)

out_dir = tempfile.mkdtemp(prefix="giant-voice-")
n = 0
for line in sys.stdin:
    line = line.rstrip("\n")
    if not line:
        continue
    try:
        voice, _, text = line.partition("\t")
        samples, sr = engine(voice.strip()).synthesize(text.strip(), lang="he")
        n += 1
        path = os.path.join(out_dir, f"say{n % 20}.wav")
        sf.write(path, samples, sr)
        print(path, file=OUT, flush=True)
    except Exception as e:  # keep running whatever happens
        traceback.print_exc(file=sys.stderr)
        print("ERR " + str(e).replace("\n", " "), file=OUT, flush=True)
