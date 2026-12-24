#!/usr/bin/python3
"""Short sounds for a touch on the panel. They stay on this Mac and the phone, outside the repository.

  sounds.py cut recording.m4a folder     cut a recording into phrases at the silences
  sounds.py load folder                  put every sound of a folder on the phone, instead of the old ones
"""
import array, math, pathlib, subprocess, sys, tempfile, wave

ADB = pathlib.Path.home() / "Library/Android/sdk/platform-tools/adb"
APP = "io.github.iodiot.deskpanel"
STEP, GAP, SHORTEST = 0.02, 0.35, 0.15  # seconds


def samples(data):
    """The sound itself; the wave module can't read every header that afconvert writes."""
    at = 12
    while data[at:at + 4] != b"data":
        at += 8 + int.from_bytes(data[at + 4:at + 8], "little")
    body = data[at + 8:at + 8 + int.from_bytes(data[at + 4:at + 8], "little")]
    return array.array("h", body[:len(body) // 2 * 2])


def cut(source, folder):
    folder.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        wav = pathlib.Path(tmp) / "all.wav"
        subprocess.run(["afconvert", "-f", "WAVE", "-d", "LEI16@44100", "-c", "1", source, wav], check=True)
        rate, sound = 44100, samples(wav.read_bytes())
        size = int(rate * STEP)
        loud = [math.sqrt(sum(x * x for x in sound[i:i + size]) / size) for i in range(0, len(sound) - size, size)]
        ranked = sorted(loud)
        floor = max(120, ranked[len(ranked) // 10] * 2.5, ranked[len(ranked) * 95 // 100] * 0.06)
        parts, start, quiet = [], None, 0
        for i, level in enumerate(loud + [0] * (int(GAP / STEP) + 5)):
            if level > floor:
                start, quiet = i if start is None else start, 0
            elif start is not None:
                quiet += 1
                if quiet * STEP >= GAP:
                    if (i - quiet - start) * STEP >= SHORTEST:
                        parts.append((max(0, start - 3), i - quiet + 6))
                    start, quiet = None, 0
        for n, (a, b) in enumerate(parts, 1):
            piece, out = sound[a * size:b * size], pathlib.Path(tmp) / f"{n:02}.wav"
            with wave.open(str(out), "wb") as w:
                w.setnchannels(1), w.setsampwidth(2), w.setframerate(rate), w.writeframes(piece.tobytes())
            target = folder / f"{n:02}.m4a"
            subprocess.run(["afconvert", "-f", "m4af", "-d", "aac", "-b", "96000", out, target], check=True)
            print(f"{target.name}  from {a * STEP:6.1f} s, {len(piece) / rate:4.1f} s long")
    print(f"{len(parts)} sounds in {folder}. Delete the ones you don't want, then: sounds.py load {folder}")


def load(folder):
    files = sorted(f for f in folder.iterdir() if f.suffix.lower() in (".m4a", ".mp3", ".wav", ".ogg"))
    if not files:
        sys.exit("No sounds there")
    run = lambda command, **more: subprocess.run([ADB, "shell", f"run-as {APP} sh -c '{command}'"], check=True, **more)
    run("rm -rf files/sounds; mkdir -p files/sounds", stdin=subprocess.DEVNULL)
    for n, f in enumerate(files):
        with f.open("rb") as data:
            run(f"cat > files/sounds/{n:02}{f.suffix.lower()}", stdin=data)
    print(f"{len(files)} sounds are on the phone")


if len(sys.argv) == 4 and sys.argv[1] == "cut":
    cut(sys.argv[2], pathlib.Path(sys.argv[3]))
elif len(sys.argv) == 3 and sys.argv[1] == "load":
    load(pathlib.Path(sys.argv[2]))
else:
    sys.exit(__doc__)
