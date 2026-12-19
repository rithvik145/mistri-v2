import math

from baseline_agent import signals
from conftest import write_vib, write_wav

SPEC = {"rpm_min": 1400, "rpm_max": 1500, "rpm_source": "https://maker.example/spec"}


def feats(path):
    return signals.vibration_features(*signals.load_vibration_csv(path)).to_dict()


def test_vibration_features_rate_peak_and_velocity(tmp_path):
    f = feats(write_vib(tmp_path / "v.csv", amp=0.2))
    assert abs(f["rate"] - 200) < 1 and f["nyquist_hz"] == 100.0
    assert abs(f["peaks"][0]["hz"] - 24.5) < 0.5
    expected = 0.2 / (2 * math.pi * 24.5) / math.sqrt(2) * 1000   # mm/s RMS of a sine
    assert abs(f["velocity_mm_s"] - expected) / expected < 0.15


def test_healthy_recording_passes(tmp_path):
    out = signals.spec_compare(None, feats(write_vib(tmp_path / "v.csv")), SPEC, min_seconds=30)
    assert out["overall"] == "pass", out
    speed = next(c for c in out["checks"] if c["check"] == "running speed")
    assert speed["source"] == "https://maker.example/spec"


def test_strong_vibration_fails_iso_limit(tmp_path):
    out = signals.spec_compare(None, feats(write_vib(tmp_path / "v.csv", amp=1.5)), SPEC, min_seconds=30)
    assert out["overall"] == "fail"
    assert any(c["check"] == "vibration" and c["status"] == "fail" for c in out["checks"])


def test_twice_running_speed_warns(tmp_path):
    v = feats(write_vib(tmp_path / "v.csv", amp=0.03, f2=49.0, amp2=0.12))
    out = signals.spec_compare(None, v, SPEC, min_seconds=30)
    speed = next(c for c in out["checks"] if c["check"] == "running speed")
    assert speed["status"] == "warn" and "twice" in speed["note"]


def test_too_short_fails(tmp_path):
    out = signals.spec_compare(None, feats(write_vib(tmp_path / "v.csv", seconds=10)), SPEC, min_seconds=30)
    assert out["overall"] == "fail"


def test_speed_above_nyquist_not_checkable(tmp_path):
    v = feats(write_vib(tmp_path / "v.csv"))
    out = signals.spec_compare(None, v, {"rpm_min": 6000, "rpm_max": 6500}, min_seconds=30)
    speed = next(c for c in out["checks"] if c["check"] == "running speed")
    assert speed["status"] == "not_checkable"


def test_loudness_needs_calibration(tmp_path):
    a = signals.audio_features(*signals.load_wav(write_wav(tmp_path / "a.wav"))).to_dict()
    spec = {"noise_db": 60}
    unc = signals.spec_compare(a, None, spec, min_seconds=30)
    assert unc["checks"][0]["status"] == "not_checkable"
    assert unc["overall"] == "warn"      # nothing compared -> never a silent pass
    loud = signals.spec_compare(a, None, spec, min_seconds=30, mic_offset_db=100)  # ~ -23 dBFS + 100
    assert next(c for c in loud["checks"] if c["check"] == "loudness")["status"] == "fail"


def test_silent_audio_fails(tmp_path):
    a = signals.audio_features(*signals.load_wav(write_wav(tmp_path / "a.wav", amp=0.0001))).to_dict()
    assert signals.spec_compare(a, None, {}, min_seconds=30)["overall"] == "fail"


def test_drift_ok_alert_and_better(tmp_path):
    base = feats(write_vib(tmp_path / "b.csv", amp=0.2))
    same = feats(write_vib(tmp_path / "s.csv", amp=0.2, seed=1))
    worse = feats(write_vib(tmp_path / "w.csv", amp=1.2, seed=2))
    assert signals.drift(base, same)["status"] == "ok"
    assert signals.drift(base, worse)["status"] == "alert"
    bad_base = feats(write_vib(tmp_path / "bb.csv", amp=1.2))
    assert signals.drift(bad_base, same)["much_better_than_baseline"]
