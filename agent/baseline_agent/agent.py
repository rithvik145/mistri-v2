"""The conversation loop (Claude API, manual tool loop).

A manual loop, not Managed Agents or the SDK tool runner, because: the gate and
user consent must run in our own code between tool calls; the photo and
recordings must stay on the user's device except for the vision call; and the
recording happens on the phone, not in a hosted sandbox.
"""
from __future__ import annotations

import anthropic

from .llm import FALLBACK, MODEL
from .prompts import SYSTEM_PROMPT
from .tools import TOOL_DEFS, Tools


class Agent:
    def __init__(self, client: anthropic.Anthropic, tools: Tools, max_steps: int = 40):
        self.client, self.tools, self.max_steps = client, tools, max_steps
        self.messages: list = []

    def send(self, user_text: str) -> str:
        """One user turn: run tools until the model replies in text. Returns that text."""
        self.messages.append({"role": "user", "content": user_text})
        for _ in range(self.max_steps):
            resp = self.client.beta.messages.create(
                model=MODEL, max_tokens=16000, system=SYSTEM_PROMPT, tools=TOOL_DEFS,
                output_config={"effort": "medium"}, cache_control={"type": "ephemeral"},
                messages=self.messages, **FALLBACK)
            # Append the whole content (thinking and fallback blocks included), unchanged.
            self.messages.append({"role": "assistant", "content": resp.content})
            if resp.stop_reason == "refusal":
                return "Sorry, I can't help with that request."
            calls = [b for b in resp.content if b.type == "tool_use"]
            if resp.stop_reason != "tool_use" or not calls:
                return "\n".join(b.text for b in resp.content if b.type == "text").strip()
            results = []
            for c in calls:
                text, is_error = self.tools.run(c.name, dict(c.input))
                results.append({"type": "tool_result", "tool_use_id": c.id, "content": text, "is_error": is_error})
            self.messages.append({"role": "user", "content": results})  # all results in one message
        return "I stopped because this took too many steps. Please try again."
