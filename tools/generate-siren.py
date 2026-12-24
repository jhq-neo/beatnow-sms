"""Generate the small, offline fallback alarm asset using only Python stdlib."""
import math
import struct
import wave
from pathlib import Path

target = Path(__file__).resolve().parents[1] / 'sms-monitor/src/main/res/raw/siren.wav'
target.parent.mkdir(parents=True, exist_ok=True)
rate = 22050
samples = []
for i in range(rate * 2):
    t = i / rate
    # Alternating two-tone signal with a short click-free envelope.
    frequency = 880 if int(t * 4) % 2 == 0 else 660
    envelope = min(1.0, (t % 0.25) / 0.008, (0.25 - t % 0.25) / 0.008)
    samples.append(struct.pack('<h', int(14000 * envelope * math.sin(2 * math.pi * frequency * t))))
with wave.open(str(target), 'wb') as output:
    output.setnchannels(1)
    output.setsampwidth(2)
    output.setframerate(rate)
    output.writeframes(b''.join(samples))
print(target)
