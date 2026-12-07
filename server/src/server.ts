// Jot server: stands in for Pebble's private "Nenya" backend (POST /v2/run, POST /v2/decision)
// and answers with Claude. The app builds the agent prompt and executes tools itself; this
// server only runs inference.
//
// Env:
//   ANTHROPIC_API_KEY   Claude API key (required)
//   JOT_SECRET          path prefix the app must use, e.g. https://host/<JOT_SECRET>/v2/run (required)
//   JOT_MODEL           agent model (default claude-opus-5-5)
//   JOT_EFFORT          agent effort (default low: voice capture should feel instant)
//   JOT_DECISION_MODEL  model for /v2/decision (default: JOT_MODEL)
//   PORT                default 8787

import http from "node:http";
import Anthropic from "@anthropic-ai/sdk";
import {
  decisionSchema,
  describeQuestions,
  toAppMessage,
  toClaudeMessages,
  toClaudeTools,
  toDecisionAnswers,
  type DecisionQuestion,
  type RunRequest,
} from "./convert.ts";

const SECRET = process.env.JOT_SECRET;
if (!SECRET || SECRET.length < 16) {
  console.error("JOT_SECRET must be set (16+ chars)");
  process.exit(1);
}
const MODEL = process.env.JOT_MODEL ?? "claude-opus-5-5";
const DECISION_MODEL = process.env.JOT_DECISION_MODEL ?? MODEL;
const EFFORT = (process.env.JOT_EFFORT ?? "low") as "low" | "medium" | "high" | "xhigh" | "max";
const PORT = Number(process.env.PORT ?? 8787);

const client = new Anthropic();

// Server-side refusal fallback (opt-in): a declined request is re-run on Anthropic's
// recommended model for that refusal category inside the same call.
const FALLBACK = {
  betas: ["server-side-fallback-2026-07-01"],
  fallbacks: "default",
} as const;

function log(event: string, data: Record<string, unknown> = {}) {
  console.log(JSON.stringify({ t: new Date().toISOString(), event, ...data }));
}

async function runAgent(body: RunRequest) {
  const messages = toClaudeMessages(body.conversation_history);
  if (messages.length === 0) {
    return { status: 400, json: { success: false, message: "conversation_history has no user turn" } };
  }
  const tools = toClaudeTools(body.device_tool_specifications);
  const response = await client.beta.messages.create({
    model: MODEL,
    max_tokens: 8000,
    system: body.additional_context || undefined,
    messages,
    ...(tools.length > 0 ? { tools, tool_choice: { type: "auto" as const } } : {}),
    output_config: { effort: EFFORT },
    ...FALLBACK,
  });
  log("run", {
    model: response.model,
    stop: response.stop_reason,
    in: response.usage.input_tokens,
    out: response.usage.output_tokens,
    tools: tools.length,
  });
  if (response.stop_reason === "refusal") {
    return {
      status: 200,
      json: {
        success: true,
        conversation: [{ role: "assistant", content: [{ type: "text", text: "Sorry, I can't help with that one." }] }],
        language_model_used: response.model,
      },
    };
  }
  return {
    status: 200,
    json: { success: true, conversation: [toAppMessage(response)], language_model_used: response.model },
  };
}

async function decide(body: { state: unknown; questions: Record<string, DecisionQuestion>; model?: string }) {
  const questions = body.questions ?? {};
  if (Object.keys(questions).length === 0) {
    return { status: 400, json: { success: false, message: "no questions" } };
  }
  const state = typeof body.state === "string" ? body.state : JSON.stringify(body.state, null, 2);
  const response = await client.beta.messages.create({
    model: DECISION_MODEL,
    max_tokens: 4000,
    system:
      "You are a fast, careful classifier. Read the state, then answer every question with calibrated probabilities. Output only the JSON object.",
    messages: [
      {
        role: "user",
        content: `<state>\n${state}\n</state>\n\nQuestions:\n\n${describeQuestions(questions)}`,
      },
    ],
    output_config: { effort: "low", format: { type: "json_schema", schema: decisionSchema(questions) } },
    ...FALLBACK,
  });
  if (response.stop_reason === "refusal") {
    return { status: 422, json: { success: false, message: "refused" } };
  }
  const text = response.content
    .filter((b) => b.type === "text")
    .map((b) => (b as { text: string }).text)
    .join("");
  let raw: Record<string, unknown>;
  try {
    raw = JSON.parse(text);
  } catch {
    return { status: 502, json: { success: false, message: "model returned invalid JSON" } };
  }
  log("decision", { model: response.model, questions: Object.keys(questions) });
  return {
    status: 200,
    json: {
      success: true,
      answers: toDecisionAnswers(questions, raw),
      model: response.model,
      usage: { input_tokens: response.usage.input_tokens, output_tokens: response.usage.output_tokens },
    },
  };
}

function readJson(req: http.IncomingMessage): Promise<any> {
  return new Promise((resolve, reject) => {
    const chunks: Buffer[] = [];
    let size = 0;
    req.on("data", (c: Buffer) => {
      size += c.length;
      if (size > 2_000_000) {
        reject(new Error("body too large"));
        req.destroy();
      } else chunks.push(c);
    });
    req.on("end", () => {
      try {
        resolve(JSON.parse(Buffer.concat(chunks).toString("utf8") || "{}"));
      } catch (e) {
        reject(e);
      }
    });
    req.on("error", reject);
  });
}

function send(res: http.ServerResponse, status: number, json: unknown) {
  res.writeHead(status, { "content-type": "application/json" });
  res.end(JSON.stringify(json));
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url ?? "/", "http://localhost");
  if (req.method === "GET" && url.pathname === "/health") return send(res, 200, { ok: true });
  const prefix = `/${SECRET}`;
  if (!url.pathname.startsWith(prefix + "/")) return send(res, 404, { success: false });
  const path = url.pathname.slice(prefix.length);
  if (req.method !== "POST") return send(res, 405, { success: false });
  try {
    const body = await readJson(req);
    const result =
      path === "/v2/run" ? await runAgent(body) : path === "/v2/decision" ? await decide(body) : null;
    if (!result) return send(res, 404, { success: false });
    return send(res, result.status, result.json);
  } catch (error) {
    if (error instanceof Anthropic.RateLimitError) {
      log("error", { kind: "rate_limit" });
      return send(res, 503, { success: false, message: "rate limited" });
    }
    if (error instanceof Anthropic.BadRequestError) {
      log("error", { kind: "bad_request", message: error.message });
      return send(res, 400, { success: false, message: error.message });
    }
    if (error instanceof Anthropic.APIError) {
      log("error", { kind: "api", status: error.status, message: error.message });
      return send(res, 502, { success: false, message: error.message });
    }
    log("error", { kind: "internal", message: String(error) });
    return send(res, 500, { success: false, message: "internal error" });
  }
});

server.listen(PORT, "127.0.0.1", () => log("listening", { port: PORT, model: MODEL, effort: EFFORT }));
