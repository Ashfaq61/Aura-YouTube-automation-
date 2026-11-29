/**
 * Provider-Independent AI & Media Routing Engine with cost ordering, rate-limit tracking, and fallback.
 */
export async function routeWithFallback(providers, taskFn) {
  const ordered = [...providers]
    .filter((p) => p.enabled !== false && !p.rateLimited)
    .sort((a, b) => Number(a.costPer1k || 0) - Number(b.costPer1k || 0));

  const errors = [];
  for (const provider of ordered) {
    try {
      const output = await taskFn(provider);
      return {
        ok: true,
        providerId: provider.id,
        model: provider.model,
        costUsd: Number(provider.costPer1k || 0),
        output,
        fallbackAttempts: errors.length
      };
    } catch (err) {
      errors.push({ providerId: provider.id, message: err?.message || String(err) });
      if (String(err?.message || '').includes('429')) {
        provider.rateLimited = true;
      }
    }
  }
  return {
    ok: false,
    errors
  };
}
