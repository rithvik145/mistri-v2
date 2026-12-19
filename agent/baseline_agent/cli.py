"""Terminal front end. The phone app replaces CliIO with its camera, sensors and dialogs.

  python -m baseline_agent.cli onboard
  python -m baseline_agent.cli monitor <baseline-id> [--wav live.wav] [--vib live.csv]
"""
from __future__ import annotations

import argparse
import os

from . import signals
from .store import BaselineStore


class CliIO:
    def ask_photo(self, role, guidance):
        print(f"\n[camera: {role}] {guidance}")
        p = input("Path to photo (blank to skip): ").strip().strip('"')
        return p if p and os.path.isfile(p) else None

    def confirm(self, question):
        return input(f"\n{question} [y/N]: ").strip().lower() in ("y", "yes")

    def record(self, mode, seconds):
        print(f"\n[record {mode}, {seconds:.0f} s] Start the machine, put the phone in place, then record.")
        out = {}
        if mode in ("audio", "both"):
            out["audio"] = input("Path to WAV recording: ").strip().strip('"') or None
        if mode in ("vibration", "both"):
            out["vibration"] = input("Path to vibration CSV (t,x,y,z): ").strip().strip('"') or None
        return out


def onboard():
    import anthropic

    from .agent import Agent
    from .tools import Tools
    agent = Agent(anthropic.Anthropic(), Tools(anthropic.Anthropic(), CliIO(), BaselineStore()))
    print(agent.send("Hi, I want to set up monitoring for my machine."))
    while True:
        try:
            text = input("\nyou> ").strip()
        except EOFError:
            break
        if text in ("quit", "exit"):
            break
        print(agent.send(text))


def monitor(bid, wav, vib):
    base = BaselineStore().load(bid)
    live = {}
    if wav:
        live["audio"] = signals.audio_features(*signals.load_wav(wav)).to_dict()
    if vib:
        live["vibration"] = signals.vibration_features(*signals.load_vibration_csv(vib)).to_dict()
    for kind, feat in live.items():
        ref = base["recording"].get(kind)
        if not ref:
            print(f"{kind}: no baseline for this channel")
            continue
        if abs(feat["rate"] - ref["rate"]) > 0.05 * ref["rate"]:
            print(f"{kind}: sampling rate changed ({ref['rate']:.0f} -> {feat['rate']:.0f} Hz); results may differ")
        d = signals.drift(ref, feat)
        print(f"{kind}: {d['status']} (drift score {d['score']}, level {d['level_change_db']:+} dB)")
        if d["much_better_than_baseline"]:
            print("  The machine is now much quieter/smoother than its baseline. The baseline may have been "
                  "learned while it was faulty. Consider a new check and re-learning.")


def main():
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("onboard")
    m = sub.add_parser("monitor")
    m.add_argument("baseline_id")
    m.add_argument("--wav")
    m.add_argument("--vib")
    a = ap.parse_args()
    if a.cmd == "onboard":
        onboard()
    else:
        monitor(a.baseline_id, a.wav, a.vib)


if __name__ == "__main__":
    main()
