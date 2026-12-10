// Turns a video link into YouTube's player, only when the reader clicks it.
// Until then nothing from YouTube loads. Without this script the link simply opens YouTube.
document.addEventListener('click', function (event) {
	var link = event.target.closest('a.video-link[data-video]');
	if (!link || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
	var id = link.getAttribute('data-video');
	if (!/^[A-Za-z0-9_-]{11}$/.test(id)) return;
	event.preventDefault();
	var frame = document.createElement('iframe');
	frame.src = 'https://www.youtube-nocookie.com/embed/' + id + '?autoplay=1';
	frame.title = 'YouTube video';
	frame.allow = 'autoplay; encrypted-media; picture-in-picture; fullscreen';
	frame.allowFullscreen = true;
	frame.referrerPolicy = 'strict-origin-when-cross-origin';
	var figure = link.closest('figure');
	figure.replaceChildren(frame);
	figure.classList.add('playing');
});
