// Everything here is optional: each form also works without JavaScript.
document.querySelectorAll('form[data-autosubmit]').forEach(form => {
  form.classList.add('enhanced');
  form.addEventListener('change', () => { if (form.reportValidity()) form.requestSubmit(); });
});

document.querySelectorAll('form[data-confirm]').forEach(form => {
  form.addEventListener('submit', event => { if (!confirm(form.dataset.confirm)) event.preventDefault(); });
});

// The server already ignores a repeated order; this just shows that the first click worked.
document.querySelectorAll('form[data-once]').forEach(form => {
  const button = form.querySelector('button');
  form.addEventListener('submit', () => { button.disabled = true; });
  window.addEventListener('pageshow', () => { button.disabled = false; });
});

document.querySelectorAll('input[data-max-bytes]').forEach(input => {
  input.addEventListener('change', () => {
    const tooBig = input.files[0]?.size > Number(input.dataset.maxBytes);
    input.setCustomValidity(tooBig ? 'Choose a file of up to 5 MB.' : '');
    input.reportValidity();
  });
});
