/** Renders the latest published version of a policy: policy.html?type=RETURNS */
(function () {
  const NAMES = { TERMS: 'Terms & Conditions', PRIVACY: 'Privacy Policy', RETURNS: 'Damaged or Wrong Items',
    SHIPPING: 'Store Pickup Policy', CANCELLATION: 'Cancellation Policy', GRIEVANCE: 'Grievance Redressal Policy' };
  const FALLBACK = { TERMS: 'terms.html', PRIVACY: 'privacy.html', SHIPPING: 'shipping.html', RETURNS: 'shipping.html#damaged' };

  /** Plain text to safe HTML: "## " lines become headings, "- " lines list items, blank lines paragraphs. */
  function render(text) {
    return String(text).split(/\n\s*\n/).map(block => {
      const lines = block.split('\n');
      if (lines.every(l => /^\s*-\s+/.test(l))) {
        return '<ul>' + lines.map(l => `<li>${escapeHtml(l.replace(/^\s*-\s+/, ''))}</li>`).join('') + '</ul>';
      }
      return lines.map(l => /^##\s+/.test(l) ? `<h2>${escapeHtml(l.replace(/^##\s+/, ''))}</h2>`
        : `<p>${escapeHtml(l)}</p>`).join('');
    }).join('');
  }

  document.addEventListener('DOMContentLoaded', async () => {
    const type = (new URLSearchParams(location.search).get('type') || 'TERMS').toUpperCase();
    const name = NAMES[type] || 'Policy';
    document.title = `${name} — Bapi Digital`;
    document.getElementById('policyTitle').textContent = name;
    document.getElementById('crumb').textContent = name;
    const body = document.getElementById('policyBody');
    try {
      const p = await API.legal.policy(type);
      document.getElementById('policyMeta').textContent =
        `Version ${p.version} · effective ${new Date(p.effectiveFrom).toLocaleDateString('en-IN', { dateStyle: 'long' })}`;
      body.innerHTML = render(p.content);
    } catch (e) {
      if (FALLBACK[type]) { location.replace(FALLBACK[type]); return; }
      body.innerHTML = '<p>This policy has not been published yet. Please contact us for details.</p>';
    }
  });
})();
