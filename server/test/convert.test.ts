import { test } from "node:test";
import assert from "node:assert/strict";
import {
  decisionSchema,
  toAppMessage,
  toClaudeMessages,
  toClaudeTools,
  toDecisionAnswers,
  type AppMessage,
} from "../src/convert.ts";

test("tool loop history becomes alternating Claude turns with tool results merged", () => {
  const history: AppMessage[] = [
    { role: "user", content: "remind me to call mum at 6 and add milk to shopping" },
    {
      role: "assistant",
      content: null,
      tool_calls: [
        { id: "t1", type: "function", function: { name: "reminders__create", arguments: '{"message":"Call mum"}' } },
        { id: "t2", type: "function", function: { name: "lists__add", arguments: '{"list":"shopping","item":"milk"}' } },
      ],
    },
    { role: "tool", tool_call_id: "t1", content: '{"result":"ok"}' },
    { role: "tool", tool_call_id: "t2", content: '{"result":"ok"}' },
  ];
  const msgs = toClaudeMessages(history);
  assert.equal(msgs.length, 3);
  assert.deepEqual(msgs.map((m) => m.role), ["user", "assistant", "user"]);
  const assistant = msgs[1].content as any[];
  assert.equal(assistant[0].type, "tool_use");
  assert.deepEqual(assistant[1].input, { list: "shopping", item: "milk" });
  const results = msgs[2].content as any[];
  assert.deepEqual(results.map((r) => r.tool_use_id), ["t1", "t2"]);
});

test("leading assistant turns and empty messages are dropped", () => {
  const msgs = toClaudeMessages([
    { role: "assistant", content: "hello" },
    { role: "user", content: "  " },
    { role: "user", content: "note: gate code 4321" },
  ]);
  assert.equal(msgs.length, 1);
  assert.equal(msgs[0].role, "user");
});

test("bad tool-call JSON degrades to empty input instead of throwing", () => {
  const msgs = toClaudeMessages([
    { role: "user", content: "x" },
    { role: "assistant", tool_calls: [{ id: "a", type: "function", function: { name: "n", arguments: "{oops" } }] },
  ]);
  assert.deepEqual((msgs[1].content as any[])[0].input, {});
});

test("tool declarations map to Claude input_schema", () => {
  const tools = toClaudeTools([
    {
      type: "function",
      function: {
        name: "notes__create",
        description: "Create a note",
        parameters: { type: "object", properties: { text: { type: "string" } }, required: ["text"] },
      },
    },
  ]);
  assert.equal(tools[0].name, "notes__create");
  assert.deepEqual(tools[0].input_schema.required, ["text"]);
  assert.equal((tools[0].input_schema as any).additionalProperties, false);
});

test("Claude response maps back to an OpenAI-style assistant message", () => {
  const msg = toAppMessage({
    content: [
      { type: "thinking", thinking: "", signature: "s" } as any,
      { type: "text", text: "On it." } as any,
      { type: "tool_use", id: "tu1", name: "notes__create", input: { text: "gate 4321" } } as any,
    ],
  });
  assert.deepEqual(msg.content, [{ type: "text", text: "On it." }]);
  assert.equal(msg.tool_calls?.[0].function?.name, "notes__create");
  assert.equal(msg.tool_calls?.[0].function?.arguments, '{"text":"gate 4321"}');
});

test("only blocks after a fallback boundary are returned", () => {
  const msg = toAppMessage({
    content: [
      { type: "text", text: "partial from declined model" } as any,
      { type: "fallback", from: { model: "a" }, to: { model: "b" } } as any,
      { type: "text", text: "Done" } as any,
    ],
  });
  assert.deepEqual(msg.content, [{ type: "text", text: "Done" }]);
  assert.equal(msg.tool_calls, undefined);
});

test("decision answers: choice picks the most likely option, noul is clamped, score is weighted", () => {
  const questions = {
    intent: { type: "choice" as const, criteria: { note: null, reminder: "has a task with a time", question: null } },
    isQuestion: { type: "noul" as const },
    complexity: { type: "score" as const, criteria: ["trivial", "simple", "complex"] },
  };
  const schema = decisionSchema(questions) as any;
  assert.deepEqual(schema.required, ["intent", "isQuestion", "complexity"]);
  const answers = toDecisionAnswers(questions, {
    intent: { note: 0.2, reminder: 0.6, question: 0.2 },
    isQuestion: 1.7,
    complexity: { "0": 0, "1": 0.5, "2": 0.5 },
  });
  assert.deepEqual(answers.intent, {
    type: "choice",
    choice: "reminder",
    confidence: 0.6,
    probabilities: { note: 0.2, reminder: 0.6, question: 0.2 },
  });
  assert.deepEqual(answers.isQuestion, { type: "noul", noul: 1 });
  assert.equal((answers.complexity as any).score, 1.5);
});
