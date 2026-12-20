package io.github.sudantha1.nexus.core.media

/**
 * Lightweight, low-CPU injected JavaScript media & visibility bridge.
 * - Uses passive capturing listeners on window (zero DOM polling / zero MutationObserver).
 * - Syncs HTML5 <video>/<audio> + navigator.mediaSession metadata and playback actions.
 * - Optionally guards Page Visibility events so m.youtube.com & HTML5 streams continue playing
 *   across screen lock and tab switches when Background Playback is enabled.
 */
object MediaBridgeScript {

    fun buildInjectionScript(enableBackgroundVisibilityGuard: Boolean): String = """
        (function() {
            if (window.__nexusMediaBridgeInstalled) {
                window.__nexusBgGuard = $enableBackgroundVisibilityGuard;
                return;
            }
            window.__nexusMediaBridgeInstalled = true;
            window.__nexusBgGuard = $enableBackgroundVisibilityGuard;

            // 1. Optional Page Visibility Lock-Survival Guard (for m.youtube.com & HTML5 media)
            if (window.__nexusBgGuard) {
                try {
                    Object.defineProperty(document, 'hidden', {
                        configurable: true,
                        get: function() { return false; }
                    });
                    Object.defineProperty(document, 'visibilityState', {
                        configurable: true,
                        get: function() { return 'visible'; }
                    });
                    Object.defineProperty(document, 'webkitHidden', {
                        configurable: true,
                        get: function() { return false; }
                    });
                    Object.defineProperty(document, 'webkitVisibilityState', {
                        configurable: true,
                        get: function() { return 'visible'; }
                    });
                    var blockVis = function(e) {
                        if (window.__nexusBgGuard) {
                            e.stopImmediatePropagation();
                        }
                    };
                    document.addEventListener('visibilitychange', blockVis, true);
                    document.addEventListener('webkitvisibilitychange', blockVis, true);
                    window.addEventListener('pagehide', blockVis, true);
                } catch (_) {}
            }

            var activeEl = null;
            var savedVolume = 1.0;
            var isDucked = false;
            var lastReportMs = 0;
            var msHandlers = {};
            var msMeta = { title: '', artist: '', artwork: '' };

            // 2. Non-destructive hook on navigator.mediaSession to capture rich track metadata & playlist handlers
            try {
                if (navigator.mediaSession) {
                    var origSetAction = navigator.mediaSession.setActionHandler.bind(navigator.mediaSession);
                    navigator.mediaSession.setActionHandler = function(action, fn) {
                        if (typeof fn === 'function') {
                            msHandlers[action] = fn;
                        } else {
                            delete msHandlers[action];
                        }
                        try { origSetAction(action, fn); } catch (_) {}
                    };
                }
            } catch (_) {}

            function readMediaSessionMeta() {
                try {
                    var md = navigator.mediaSession && navigator.mediaSession.metadata;
                    if (md) {
                        msMeta.title = md.title || '';
                        msMeta.artist = md.artist || md.album || '';
                        if (md.artwork && md.artwork.length > 0) {
                            var best = md.artwork[md.artwork.length - 1];
                            msMeta.artwork = (best && best.src) ? best.src : '';
                        }
                    }
                } catch (_) {}
            }

            function fallbackArtwork() {
                if (msMeta.artwork) return msMeta.artwork;
                if (activeEl && activeEl.tagName === 'VIDEO' && activeEl.poster) return activeEl.poster;
                var og = document.querySelector('meta[property="og:image"], meta[name="twitter:image"]');
                return (og && og.content) ? og.content : '';
            }

            function reportState(force) {
                var now = Date.now();
                if (!force && (now - lastReportMs) < 950) return;
                lastReportMs = now;
                if (!window.NexusMedia || !activeEl) return;

                readMediaSessionMeta();
                var dur = (isFinite(activeEl.duration) && activeEl.duration > 0)
                    ? Math.round(activeEl.duration * 1000) : 0;
                var pos = (isFinite(activeEl.currentTime) && activeEl.currentTime >= 0)
                    ? Math.round(activeEl.currentTime * 1000) : 0;
                var vw = activeEl.videoWidth || 0;
                var vh = activeEl.videoHeight || 0;
                var src = activeEl.currentSrc || activeEl.src || '';
                if (src.indexOf('blob:') === 0) src = '';

                var payload = JSON.stringify({
                    hasMedia: true,
                    isPlaying: !activeEl.paused && !activeEl.ended,
                    title: msMeta.title || document.title || location.hostname,
                    artist: msMeta.artist || location.hostname,
                    pageHost: location.hostname || '',
                    pageUrl: location.href || '',
                    artworkUrl: fallbackArtwork(),
                    streamUrl: src,
                    positionMs: pos,
                    durationMs: dur,
                    videoWidth: vw,
                    videoHeight: vh
                });
                try { window.NexusMedia.onMediaStateJson(payload); } catch (_) {}
            }

            function onMediaEvent(e) {
                var t = e && e.target;
                if (!t || (t.tagName !== 'VIDEO' && t.tagName !== 'AUDIO')) return;
                activeEl = t;
                var force = e.type !== 'timeupdate';
                reportState(force);
            }

            window.addEventListener('play', onMediaEvent, { capture: true, passive: true });
            window.addEventListener('playing', onMediaEvent, { capture: true, passive: true });
            window.addEventListener('pause', onMediaEvent, { capture: true, passive: true });
            window.addEventListener('ended', onMediaEvent, { capture: true, passive: true });
            window.addEventListener('loadedmetadata', onMediaEvent, { capture: true, passive: true });
            window.addEventListener('durationchange', onMediaEvent, { capture: true, passive: true });
            window.addEventListener('timeupdate', onMediaEvent, { capture: true, passive: true });

            function pickActiveMedia() {
                if (activeEl && document.contains(activeEl)) return activeEl;
                var all = document.querySelectorAll('video, audio');
                for (var i = 0; i < all.length; i++) {
                    if (!all[i].paused) { activeEl = all[i]; return activeEl; }
                }
                if (all.length > 0) activeEl = all[0];
                return activeEl;
            }

            window.__nexusMediaControl = function(cmd, argMs) {
                var el = pickActiveMedia();
                try {
                    if (cmd === 'play') {
                        if (msHandlers['play']) msHandlers['play']();
                        if (el && el.paused) { var p = el.play(); if (p && p.catch) p.catch(function(){}); }
                    } else if (cmd === 'pause') {
                        if (msHandlers['pause']) msHandlers['pause']();
                        var list = document.querySelectorAll('video, audio');
                        for (var i = 0; i < list.length; i++) { try { list[i].pause(); } catch(_){} }
                    } else if (cmd === 'toggle') {
                        if (el && !el.paused) {
                            window.__nexusMediaControl('pause', 0);
                        } else {
                            window.__nexusMediaControl('play', 0);
                        }
                    } else if (cmd === 'prev') {
                        if (msHandlers['previoustrack']) {
                            msHandlers['previoustrack']();
                        } else if (el) {
                            el.currentTime = Math.max(0, (el.currentTime || 0) - 10);
                        }
                    } else if (cmd === 'next') {
                        if (msHandlers['nexttrack']) {
                            msHandlers['nexttrack']();
                        } else {
                            var ytNext = document.querySelector('.ytp-next-button, [aria-label="Next video"]');
                            if (ytNext) ytNext.click();
                            else if (el && isFinite(el.duration)) {
                                el.currentTime = Math.min(el.duration, (el.currentTime || 0) + 10);
                            }
                        }
                    } else if (cmd === 'seek' && el && typeof argMs === 'number') {
                        if (msHandlers['seekto']) {
                            msHandlers['seekto']({ seekTime: argMs / 1000.0 });
                        }
                        el.currentTime = Math.max(0, argMs / 1000.0);
                    } else if (cmd === 'stop') {
                        if (msHandlers['stop']) msHandlers['stop']();
                        var allEls = document.querySelectorAll('video, audio');
                        for (var j = 0; j < allEls.length; j++) { try { allEls[j].pause(); } catch(_){} }
                    } else if (cmd === 'duck' && el && !isDucked) {
                        savedVolume = el.volume;
                        el.volume = Math.max(0.15, savedVolume * 0.25);
                        isDucked = true;
                    } else if (cmd === 'unduck' && el && isDucked) {
                        el.volume = savedVolume;
                        isDucked = false;
                    }
                } catch (_) {}
                setTimeout(function() { reportState(true); }, 120);
            };
        })();
    """.trimIndent()
}
