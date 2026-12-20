package io.github.sudantha1.nexus.core.power

/**
 * Clean distraction-free Reader Mode DOM extractor supporting LTR, RTL (Arabic/Hebrew/Thaana),
 * and Indic/Sinhala Unicode scripts with accurate reading-time estimation.
 */
object ReaderModeExtractor {

    fun buildExtractionScript(): String = """
        (function() {
            try {
                var root = document.querySelector('article, [role="main"], main, .post-content, .article-body, .entry-content')
                    || document.body;
                if (!root) {
                    window.NexusReader && window.NexusReader.onReaderJson('');
                    return;
                }

                var titleEl = document.querySelector('h1') || document.querySelector('title');
                var title = (titleEl ? titleEl.innerText : document.title || '').trim();
                var authorMeta = document.querySelector('meta[name="author"], [rel="author"], .byline, .author');
                var byline = authorMeta ? (authorMeta.content || authorMeta.innerText || '').trim() : '';
                var siteMeta = document.querySelector('meta[property="og:site_name"]');
                var siteName = siteMeta ? (siteMeta.content || '').trim() : location.hostname.replace(/^www\./, '');

                var htmlLang = (document.documentElement.getAttribute('lang') || '').trim();
                var docDir = (document.documentElement.getAttribute('dir') || document.body.getAttribute('dir') || '').toLowerCase();
                var computedDir = window.getComputedStyle(root).direction || '';
                var isRtl = (docDir === 'rtl' || computedDir === 'rtl');

                var nodes = root.querySelectorAll('h2, h3, h4, p, blockquote, pre, li');
                var blocks = [];
                var seen = new Set();
                var totalWords = 0;

                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    if (el.closest('nav, footer, header, aside, form, script, style, noscript, [aria-hidden="true"]')) {
                        continue;
                    }
                    var tag = el.tagName;
                    var text = (el.innerText || '').replace(/\s+\n/g, '\n').replace(/[ \t]+/g, ' ').trim();
                    if (!text) continue;
                    if ((tag === 'P' || tag === 'LI') && text.length < 24) continue;
                    if (seen.has(text)) continue;
                    seen.add(text);

                    var type = 'PARAGRAPH';
                    if (tag === 'H2' || tag === 'H3' || tag === 'H4') type = 'HEADING';
                    else if (tag === 'BLOCKQUOTE') type = 'QUOTE';
                    else if (tag === 'PRE') type = 'CODE';
                    else if (tag === 'LI') type = 'LIST_ITEM';

                    blocks.push({ type: type, text: text });
                    totalWords += text.split(/\s+/).length;
                    if (blocks.length >= 260) break;
                }

                // Fallback if page uses non-semantic div text blocks
                if (blocks.length === 0) {
                    var rawText = (root.innerText || '').trim();
                    var parts = rawText.split(/\n{2,}/);
                    for (var j = 0; j < parts.length && blocks.length < 150; j++) {
                        var chunk = parts[j].trim();
                        if (chunk.length >= 30) {
                            blocks.push({ type: 'PARAGRAPH', text: chunk });
                            totalWords += chunk.split(/\s+/).length;
                        }
                    }
                }

                if (!isRtl && blocks.length > 0) {
                    var sample = blocks[0].text;
                    isRtl = /[\u0591-\u07FF\uFB1D-\uFDFD\uFE70-\uFEFC]/.test(sample);
                }

                var estMinutes = Math.max(1, Math.round(totalWords / 200));
                var result = JSON.stringify({
                    title: title || document.title || location.hostname,
                    byline: byline.slice(0, 120),
                    siteName: siteName,
                    lang: htmlLang,
                    isRtl: isRtl,
                    estimatedMinutes: estMinutes,
                    blocks: blocks
                });
                window.NexusReader && window.NexusReader.onReaderJson(result);
            } catch (e) {
                window.NexusReader && window.NexusReader.onReaderJson('');
            }
        })();
    """.trimIndent()
}
