from baseline_agent import imagecheck
from conftest import write_photo


def test_good_photo(tmp_path):
    q = imagecheck.quality(write_photo(tmp_path / "a.jpg"))
    assert q["ok"], q


def test_blurry_dark_small(tmp_path):
    assert any("blurry" in n for n in imagecheck.quality(write_photo(tmp_path / "b.jpg", blur=8))["notes"])
    assert any("dark" in n for n in imagecheck.quality(write_photo(tmp_path / "d.jpg", dark=True))["notes"])
    assert any("small" in n for n in imagecheck.quality(write_photo(tmp_path / "s.jpg", size=(400, 300)))["notes"])


def test_not_an_image(tmp_path):
    p = tmp_path / "x.jpg"
    p.write_text("hello")
    assert not imagecheck.quality(str(p))["ok"]


def test_resized_size_matches_api_guide():
    assert imagecheck.resized_size(1920, 1080, 1568, 1568) == (1456, 819)
    assert imagecheck.resized_size(1075, 1520, 1568, 1568) == (924, 1307)


def test_for_model_strips_to_model_size(tmp_path):
    data, w, h = imagecheck.for_model(write_photo(tmp_path / "big.jpg", size=(4000, 3000)))
    assert data[:2] == b"\xff\xd8" and (w, h) == imagecheck.resized_size(4000, 3000)
