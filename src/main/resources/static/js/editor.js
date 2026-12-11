// The "Add an image" button in the editor. It uploads the chosen image and puts its Markdown
// where the cursor is, with the description selected so it can be typed over.
// Without this script the button stays hidden and the link to the images page does the job.
document.addEventListener('DOMContentLoaded', function () {
	var box = document.querySelector('.add-image[data-upload]');
	var form = box && box.closest('form');
	var body = form && form.querySelector('textarea[name="body"]');
	var token = form && form.querySelector('input[name="_csrf"]');
	if (!body || !token || !window.fetch) return;

	var button = box.querySelector('button');
	var picker = box.querySelector('input[type="file"]');
	var status = box.querySelector('[role="status"]');
	box.hidden = false;
	var link = document.querySelector('.images-link');
	if (link) link.hidden = true;

	button.addEventListener('click', function () {
		picker.click();
	});

	picker.addEventListener('change', function () {
		var file = picker.files[0];
		if (!file) return;
		var start = body.selectionStart;
		var end = body.selectionEnd;
		var data = new FormData();
		data.append('file', file);
		data.append('_csrf', token.value);
		button.disabled = true;
		status.textContent = 'Uploading ' + file.name + '…';

		fetch(box.getAttribute('data-upload'), { method: 'POST', body: data, credentials: 'same-origin' })
			.then(function (response) {
				return response.text().then(function (text) {
					if (!response.ok || response.redirected) {
						throw new Error(response.status === 400 ? text : 'The upload failed. Are you still signed in?');
					}
					return text.trim();
				});
			})
			.then(function (address) {
				insert(address, start, end);
				status.textContent = 'Added. Describe the image where it is selected.';
			})
			.catch(function (error) {
				status.textContent = error.message;
			})
			.finally(function () {
				button.disabled = false;
				picker.value = '';
			});
	});

	function insert(address, start, end) {
		var before = body.value.slice(0, start);
		var after = body.value.slice(end);
		var description = 'describe the image';
		var lead = before === '' || /\n\n$/.test(before) ? '' : (/\n$/.test(before) ? '\n' : '\n\n');
		var markdown = lead + '![' + description + '](' + address + ')\n\n';
		body.value = before + markdown + after.replace(/^\n+/, '');
		var from = before.length + lead.length + 2;
		body.focus();
		body.setSelectionRange(from, from + description.length);
	}
});
