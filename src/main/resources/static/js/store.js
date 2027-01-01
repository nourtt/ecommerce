// Everything here is optional: each form also works without JavaScript.
// Events are handled on the document, so parts of a page that are replaced later keep working.
document.documentElement.classList.add('js');

document.addEventListener('change', event => {
  const form = event.target.closest('form[data-autosubmit]');
  if (form && form.reportValidity()) form.requestSubmit();

  const input = event.target;
  if (input.matches('input[data-max-bytes]')) {
    const tooBig = input.files[0]?.size > Number(input.dataset.maxBytes);
    input.setCustomValidity(tooBig ? 'Choose a file of up to 5 MB.' : '');
    input.reportValidity();
  }
});

document.addEventListener('submit', event => {
  const form = event.target;
  if (form.dataset.confirm && !confirm(form.dataset.confirm)) {
    event.preventDefault();
    return;
  }
  // The server already ignores a repeated order or payment; this just shows that the first click worked.
  if ('once' in form.dataset) form.querySelector('button').disabled = true;
});
window.addEventListener('pageshow', () => {
  document.querySelectorAll('form[data-once] button').forEach(button => { button.disabled = false; });
});

document.addEventListener('click', async event => {
  const button = event.target.closest('[data-copy]');
  if (!button) return;
  const input = document.querySelector(button.dataset.copy);
  input.select();
  try {
    await navigator.clipboard.writeText(input.value);
    button.textContent = 'Copied';
  } catch {
    button.textContent = 'Press Ctrl+C or ⌘C to copy'; // the link is already selected
  }
});

// Shared carts: when the server says something changed, fetch the cart again.
if (document.getElementById('live')) {
  const { live, events } = document.getElementById('live').dataset;
  let source;
  let retry;
  let waiting = false;

  const busy = () => document.activeElement?.matches('#live input[type=number]');

  const refresh = async () => {
    if (busy()) { // don't take a field away from someone who is typing in it
      waiting = true;
      return;
    }
    waiting = false;
    const response = await fetch(live).catch(() => null);
    if (!response) return; // offline; the event stream reconnects and refreshes
    if (response.redirected || response.status === 404) { // signed out, or the cart was deleted
      location.reload();
      return;
    }
    if (!response.ok || busy()) return;
    const page = new DOMParser().parseFromString(await response.text(), 'text/html');
    document.getElementById('live').replaceWith(page.getElementById('live'));
  };

  // Only while visible: browsers allow few open connections per site, and every tab would hold one.
  const connect = () => {
    source?.close();
    if (document.hidden) return;
    source = new EventSource(events);
    source.addEventListener('open', refresh); // catches up on anything missed
    source.addEventListener('changed', refresh);
    source.addEventListener('error', () => {
      if (source.readyState !== EventSource.CLOSED) return; // the browser is already reconnecting
      refresh(); // goes to the sign-in page if that's why it was refused
      clearTimeout(retry);
      retry = setTimeout(connect, 10000);
    });
  };

  document.addEventListener('visibilitychange', connect);
  document.addEventListener('focusout', () => setTimeout(() => { if (waiting) refresh(); }));
  window.addEventListener('pagehide', () => source?.close());
  connect();
}
