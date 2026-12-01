package com.adityapednekar.pimsync.agent;

/**
 * Strategy interface for talking to a language model.
 * Implementations are chosen by the app.llm.mode property.
 */
public interface LlmProvider {

    /** Sends the prompts to the model and returns its raw text reply. */
    String complete(String systemPrompt, String userPrompt);
}
