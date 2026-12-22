// Sends the comment form without leaving the page. If the comment is refused, for example for
// having fewer than three words, the reason appears in a box above the form and the text stays.
// If it is saved, the post opens again at its comments. Without this script the form still works:
// a refusal opens as a page of its own with the text kept.
document.addEventListener('submit', function (event) {
	var form = event.target;
	if (!form.matches('.comment-form form') || !window.fetch) return;
	event.preventDefault();
	var button = form.querySelector('button[type="submit"]');
	if (button) button.disabled = true;
	fetch(form.action, {
		method: 'POST',
		body: new URLSearchParams(new FormData(form)),
		headers: { 'X-Requested-With': 'fetch' },
		credentials: 'same-origin'
	}).then(function (response) {
		if (!response.ok) throw new Error('Comment answered ' + response.status);
		if (response.redirected) {
			// Saved: show the post again, at its comments.
			var target = new URL(response.url);
			target.hash = 'comments';
			if (target.pathname + target.search === location.pathname + location.search) {
				history.replaceState(null, '', target);
				location.reload();
			} else {
				location.assign(target);
			}
			return;
		}
		var started = response.headers.get('X-Comment-Started');
		if (started && form.elements.started) form.elements.started.value = started;
		return response.text().then(function (html) {
			var box = form.parentNode.querySelector('.comment-error');
			if (!box) {
				box = document.createElement('div');
				box.className = 'comment-error';
				box.setAttribute('role', 'alert');
				form.parentNode.insertBefore(box, form);
			}
			// The message comes from this site, and the template escapes it.
			box.innerHTML = html;
			if (button) button.disabled = false;
			form.elements.body.focus();
		});
	}).catch(function () {
		// Something failed on the way: send the form the plain way.
		form.submit();
	});
});
