// Converts between the app's OpenAI-style wire format (what Pebble's "Nenya" server spoke)
// and the Claude Messages API. Pure functions, so they can be unit tested without the network.

import type {
  BetaContentBlock,
  BetaContentBlockParam,
  BetaMessage,
  BetaMessageParam,
  BetaTool,
  BetaToolResultBlockParam,
} from "@anthropic-ai/sdk/resources/beta/messages/messages";

// ---- App wire types (mirror experimental/.../ring/api/NenyaClient.kt) ----

export type Role = "user" | "assistant" | "tool";

export interface AppToolCall {
  id: string;
  type: string;
  function?: { name: string; arguments: string };
}

export interface AppMessage {
  role: Role;
  content?: string | null;
  tool_calls?: AppToolCall[] | null;
  tool_call_id?: string | null;
}

export interface AppToolDeclaration {
  type?: string;
  function?: {
    name: string;
    description: string;
    parameters: {
      type?: string;
      properties: Record<string, unknown>;
      required?: string[];
      additionalProperties?: boolean;
    };
    strict?: boolean;
  };
}

export interface RunRequest {
  device_tool_specifications?: AppToolDeclaration[];
  conversation_history?: AppMessage[];
  additional_context?: string;
  model_type?: string | null;
}

export interface OpenAIContentPart {
  type: "text";
  text: string;
}

export interface OpenAIMessage {
  role: "assistant";
  content: OpenAIContentPart[] | null;
  tool_calls?: AppToolCall[];
}

// ---- Request conversion ----

export function toClaudeTools(specs: AppToolDeclaration[] = []): BetaTool[] {
  return specs
    .filter((s) => s.function)
    .map((s) => {
      const fn = s.function!;
      return {
        name: fn.name,
        description: fn.description ?? "",
        input_schema: {
          type: "object" as const,
          properties: fn.parameters?.properties ?? {},
          required: fn.parameters?.required ?? [],
          additionalProperties: false,
        },
      };
    });
}

function parseArgs(raw: string | undefined): Record<string, unknown> {
  if (!raw) return {};
  try {
    const v = JSON.parse(raw);
    return v && typeof v === "object" && !Array.isArray(v) ? v : {};
  } catch {
    return {};
  }
}

/**
 * Rebuilds Claude messages from the app's history. Thinking blocks are not part of the
 * app's history, so assistant turns carry only text and tool_use blocks (a valid request:
 * the model just continues without the earlier reasoning). Consecutive same-role turns
 * (e.g. several tool results, or tool results followed by a user message) are merged.
 */
export function toClaudeMessages(history: AppMessage[] = []): BetaMessageParam[] {
  const out: BetaMessageParam[] = [];
  const push = (role: "user" | "assistant", blocks: BetaContentBlockParam[]) => {
    if (blocks.length === 0) return;
    const last = out[out.length - 1];
    if (last && last.role === role && Array.isArray(last.content)) {
      // Tool results must come first in a user turn, so keep their order as they arrive.
      (last.content as BetaContentBlockParam[]).push(...blocks);
    } else {
      out.push({ role, content: blocks });
    }
  };

  for (const m of history) {
    if (m.role === "user") {
      const text = (m.content ?? "").trim();
      if (text) push("user", [{ type: "text", text }]);
    } else if (m.role === "assistant") {
      const blocks: BetaContentBlockParam[] = [];
      const text = (m.content ?? "").trim();
      if (text) blocks.push({ type: "text", text });
      for (const call of m.tool_calls ?? []) {
        if (!call.function) continue;
        blocks.push({
          type: "tool_use",
          id: call.id,
          name: call.function.name,
          input: parseArgs(call.function.arguments),
        });
      }
      push("assistant", blocks);
    } else if (m.role === "tool" && m.tool_call_id) {
      const result: BetaToolResultBlockParam = {
        type: "tool_result",
        tool_use_id: m.tool_call_id,
        content: m.content ?? "",
      };
      push("user", [result]);
    }
  }
  // The API needs the conversation to start with a user turn.
  while (out.length > 0 && out[0].role !== "user") out.shift();
  return out;
}

// ---- Response conversion ----

/**
 * After a mid-output server-side fallback, only blocks after the last `fallback` block are the
 * fallback model's answer, so that is all we hand back to the app.
 */
function finalBlocks(content: BetaContentBlock[]): BetaContentBlock[] {
  let start = 0;
  content.forEach((b, i) => {
    if (b.type === "fallback") start = i + 1;
  });
  return content.slice(start);
}

export function toAppMessage(message: Pick<BetaMessage, "content">): OpenAIMessage {
  const blocks = finalBlocks(message.content);
  const text = blocks
    .filter((b) => b.type === "text")
    .map((b) => (b as { text: string }).text)
    .join("\n")
    .trim();
  const toolCalls: AppToolCall[] = blocks
    .filter((b) => b.type === "tool_use")
    .map((b) => {
      const t = b as { id: string; name: string; input: unknown };
      return {
        id: t.id,
        type: "function",
        function: { name: t.name, arguments: JSON.stringify(t.input ?? {}) },
      };
    });
  const msg: OpenAIMessage = {
    role: "assistant",
    content: text ? [{ type: "text", text }] : null,
  };
  if (toolCalls.length > 0) msg.tool_calls = toolCalls;
  return msg;
}

// ---- Decisions (/v2/decision) ----

export type DecisionQuestion =
  | { type: "noul"; instructions?: string; criteria?: { true?: string; false?: string } }
  | { type: "choice"; criteria: Record<string, string | null>; instructions?: string }
  | { type: "score"; criteria: string[]; instructions?: string };

export type DecisionAnswer =
  | { type: "noul"; noul: number }
  | { type: "choice"; choice: string; confidence: number; probabilities: Record<string, number> }
  | {
      type: "score";
      score: number;
      confidence: number;
      legend: Record<string, string>;
      probabilities: Record<string, number>;
    };

/** Plain-language brief for each question, used in the prompt. */
export function describeQuestions(questions: Record<string, DecisionQuestion>): string {
  return Object.entries(questions)
    .map(([name, q]) => {
      const lines = [`## ${name}`];
      if (q.instructions) lines.push(q.instructions);
      if (q.type === "noul") {
        lines.push("Answer: probability (0 to 1) that the answer is yes.");
        if (q.criteria?.true) lines.push(`Yes means: ${q.criteria.true}`);
        if (q.criteria?.false) lines.push(`No means: ${q.criteria.false}`);
      } else if (q.type === "choice") {
        lines.push("Answer: pick exactly one option and give a probability for every option (summing to 1).");
        for (const [opt, desc] of Object.entries(q.criteria)) lines.push(`- ${opt}${desc ? `: ${desc}` : ""}`);
      } else {
        lines.push("Answer: probability for each level (summing to 1). Levels, lowest first:");
        q.criteria.forEach((desc, i) => lines.push(`- ${i}: ${desc}`));
      }
      return lines.join("\n");
    })
    .join("\n\n");
}

/** JSON schema the model must fill: one probability map per question. */
export function decisionSchema(questions: Record<string, DecisionQuestion>): Record<string, unknown> {
  const properties: Record<string, unknown> = {};
  for (const [name, q] of Object.entries(questions)) {
    if (q.type === "noul") {
      properties[name] = { type: "number" };
    } else {
      const keys = q.type === "choice" ? Object.keys(q.criteria) : q.criteria.map((_, i) => String(i));
      properties[name] = {
        type: "object",
        properties: Object.fromEntries(keys.map((k) => [k, { type: "number" }])),
        required: keys,
        additionalProperties: false,
      };
    }
  }
  return {
    type: "object",
    properties,
    required: Object.keys(questions),
    additionalProperties: false,
  };
}

const clamp01 = (n: unknown) => Math.min(1, Math.max(0, typeof n === "number" && isFinite(n) ? n : 0));

function normalize(probs: Record<string, number>): Record<string, number> {
  const total = Object.values(probs).reduce((a, b) => a + b, 0);
  if (total <= 0) {
    const even = 1 / Math.max(1, Object.keys(probs).length);
    return Object.fromEntries(Object.keys(probs).map((k) => [k, even]));
  }
  return Object.fromEntries(Object.entries(probs).map(([k, v]) => [k, v / total]));
}

/** Turns the model's raw probabilities into the app's DecisionAnswer wire shapes. */
export function toDecisionAnswers(
  questions: Record<string, DecisionQuestion>,
  raw: Record<string, unknown>,
): Record<string, DecisionAnswer> {
  const answers: Record<string, DecisionAnswer> = {};
  for (const [name, q] of Object.entries(questions)) {
    const value = raw[name];
    if (q.type === "noul") {
      answers[name] = { type: "noul", noul: clamp01(value) };
      continue;
    }
    const keys = q.type === "choice" ? Object.keys(q.criteria) : q.criteria.map((_, i) => String(i));
    const obj = (value && typeof value === "object" ? value : {}) as Record<string, unknown>;
    const probs = normalize(Object.fromEntries(keys.map((k) => [k, clamp01(obj[k])])));
    const [best, confidence] = Object.entries(probs).reduce((a, b) => (b[1] > a[1] ? b : a));
    if (q.type === "choice") {
      answers[name] = { type: "choice", choice: best, confidence, probabilities: probs };
    } else {
      const score = Object.entries(probs).reduce((sum, [k, p]) => sum + Number(k) * p, 0);
      answers[name] = {
        type: "score",
        score,
        confidence,
        legend: Object.fromEntries(q.criteria.map((d, i) => [String(i), d])),
        probabilities: probs,
      };
    }
  }
  return answers;
}
