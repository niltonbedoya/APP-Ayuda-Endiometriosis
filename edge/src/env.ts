/** Worker bindings. Secrets are optional so a provider can be enabled by setting only its key. */
export interface Env {
  LLM_PROVIDER?: string;
  GEMINI_API_KEY?: string;
}
