import json
from types import SimpleNamespace as NS

from baseline_agent import llm
from baseline_agent.agent import Agent
from baseline_agent.store import BaselineStore
from baseline_agent.tools import TOOL_DEFS, Tools
from conftest import FakeBackend, FakeIO


class FakeMessages:
    def __init__(self, responses):
        self.responses, self.calls = list(responses), []

    def create(self, **kw):
        self.calls.append(dict(kw, messages=list(kw["messages"])))  # snapshot: the agent keeps appending
        return self.responses.pop(0)


def client(responses):
    m = FakeMessages(responses)
    return NS(beta=NS(messages=m)), m


def text(t, stop="end_turn"):
    return NS(stop_reason=stop, content=[NS(type="text", text=t)])


def test_web_search_drops_links_it_never_saw():
    search = NS(stop_reason="end_turn", content=[
        NS(type="web_search_tool_result", content=[NS(url="https://maker.example/fm200")]),
        NS(type="text", text="Rated 1450 rpm (https://maker.example/fm200).")])
    extracted = {"reliable": True, "matched_model": "FM-200", "healthy_appearance": "",
                 "specs": {"rpm_min": 1450, "rpm_max": 1450, "noise_db": 0, "noise_distance_m": 0,
                           "vibration_mm_s": 0, "power_w": 0, "current_a": 0, "max_temp_c": 0},
                 "spec_sources": [{"field": "rpm", "url": "https://maker.example/fm200/"},
                                  {"field": "noise_db", "url": "https://made-up.example/x"}],
                 "failure_signs": [], "reference_image_urls": [],
                 "sources": [{"title": "maker", "url": "https://maker.example/fm200"},
                             {"title": "invented", "url": "https://made-up.example/x"}], "notes": ""}
    c, m = client([search, text(json.dumps(extracted))])
    out = llm.web_search(c, "Acme", "FM-200", "motor")
    assert [s["url"] for s in out["sources"]] == ["https://maker.example/fm200"]
    assert out["specs"] == {"rpm_min": 1450, "rpm_max": 1450, "rpm_source": "https://maker.example/fm200/"}
    assert m.calls[0]["fallbacks"] == "default"
    first = m.calls[0]["messages"][0]["content"]
    assert isinstance(first, str) and "Acme FM-200 motor" in first   # text only: the user's photo never goes to search


def test_web_search_with_no_sources_is_unreliable():
    search = NS(stop_reason="end_turn", content=[NS(type="text", text="Nothing found for this model.")])
    extracted = {"reliable": True, "matched_model": "", "healthy_appearance": "", "specs": {
        "rpm_min": 0, "rpm_max": 0, "noise_db": 0, "noise_distance_m": 0, "vibration_mm_s": 0,
        "power_w": 0, "current_a": 0, "max_temp_c": 0}, "spec_sources": [], "failure_signs": [],
        "reference_image_urls": [], "sources": [{"title": "x", "url": "https://nowhere.example"}], "notes": ""}
    c, _ = client([search, text(json.dumps(extracted))])
    assert llm.web_search(c, "", "X1", "pump")["reliable"] is False


def test_refusal_raises():
    c, _ = client([NS(stop_reason="refusal", content=[])])
    try:
        llm._json_call(c, [{"type": "text", "text": "x"}], {"type": "object"}, effort="low", system="s")
    except llm.ModelError:
        return
    raise AssertionError("expected ModelError")


def test_tool_schemas_are_strict():
    for t in TOOL_DEFS:
        assert t["strict"] and t["input_schema"]["additionalProperties"] is False
        assert set(t["input_schema"]["required"]) == set(t["input_schema"]["properties"])
    assert [t["name"] for t in TOOL_DEFS] == ["image_upload", "vision_analyze", "web_search", "reference_compare",
                                              "audio_record", "spec_compare", "baseline_store"]


def test_loop_returns_gate_refusal_as_tool_error(tmp_path):
    calls = NS(stop_reason="tool_use", content=[
        NS(type="tool_use", id="t1", name="baseline_store", input={}),
        NS(type="tool_use", id="t2", name="audio_record", input={"minutes": 1, "mode": "audio"})])
    c, m = client([calls, text("I need a photo first.")])
    tools = Tools(None, FakeIO(), BaselineStore(tmp_path), backend=FakeBackend())
    reply = Agent(c, tools).send("just save it")
    assert reply == "I need a photo first."
    results = m.calls[1]["messages"][-1]
    assert results["role"] == "user" and len(results["content"]) == 2      # both results, one message
    assert all(r["is_error"] for r in results["content"])
    assert m.calls[0]["output_config"] == {"effort": "medium"}
