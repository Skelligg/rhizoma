// Sends the email sign-up form from the box without leaving the page, and puts the answer
// (thank you, or what went wrong with the form again) into the box in its place.
// Without this script the form still works and shows the same answer as a page of its own.
document.addEventListener('submit', function (event) {
	var form = event.target;
	if (!form.matches('.email-box form') || !window.fetch) return;
	event.preventDefault();
	var button = form.querySelector('button');
	if (button) button.disabled = true;
	fetch(form.action, {
		method: 'POST',
		body: new URLSearchParams(new FormData(form)),
		headers: { 'X-Requested-With': 'fetch' },
		credentials: 'same-origin'
	}).then(function (response) {
		if (!response.ok) throw new Error('Sign-up answered ' + response.status);
		return response.text();
	}).then(function (html) {
		var answer = document.createElement('div');
		answer.className = 'signup-answer';
		answer.setAttribute('role', 'status');
		answer.tabIndex = -1;
		// The answer comes from this site, and every value in it is escaped by the template.
		answer.innerHTML = html;
		(form.closest('.signup-answer') || form).replaceWith(answer);
		answer.focus();
	}).catch(function () {
		// Something failed on the way: send the form the plain way, which opens the answer as a page.
		form.submit();
	});
});
