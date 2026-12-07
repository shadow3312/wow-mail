package work.flamme.wouahmail.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AColor
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONObject
import work.flamme.wouahmail.core.blockRemoteImages
import work.flamme.wouahmail.core.deceptiveLinkDomain
import work.flamme.wouahmail.core.hostOf
import work.flamme.wouahmail.ui.AlertButton
import work.flamme.wouahmail.ui.LocalUi
import work.flamme.wouahmail.ui.UiState
import work.flamme.wouahmail.ui.openLink
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

/**
 * Port of `ui/html-document.ts`. Fitting works like Gmail: the mail is laid
 * out at the width it was designed for, then the whole page is scaled down to
 * the screen width, so nothing is cut and columns stay aligned.
 */
private const val FIT_SCRIPT = """
(function () {
  var post = function (data) { window.WouahBridge.postMessage(JSON.stringify(data)); };
  var root = document.getElementById('mailyo-root');
  var last = '';
  function fit() {
    if (!root) return;
    root.style.transform = '';
    root.style.width = '';
    var viewport = document.documentElement.clientWidth || window.innerWidth;
    var natural = Math.max(root.scrollWidth, root.offsetWidth);
    var scale = 1;
    if (natural > viewport + 1) {
      scale = viewport / natural;
      root.style.width = natural + 'px';
      root.style.transform = 'scale(' + scale + ')';
    }
    var height = Math.ceil(root.scrollHeight * scale);
    var hasQuote = !!document.querySelector('.gmail_quote, blockquote[type=cite], #divRplyFwdMsg, .yahoo_quoted, .moz-cite-prefix');
    var key = height + '|' + scale + '|' + hasQuote;
    if (key === last) return;
    last = key;
    post({ type: 'size', height: height, hasQuote: hasQuote, shrunk: scale < 0.98 });
  }
  window.__mailyoFit = fit;
  window.__mailyoToggleQuotes = function () {
    document.body.classList.toggle('show-quotes');
    setTimeout(fit, 50);
  };
  document.addEventListener('click', function (event) {
    var link = event.target.closest && event.target.closest('a[href]');
    if (!link) return;
    event.preventDefault();
    post({ type: 'link', href: link.href, text: (link.innerText || '').slice(0, 200) });
  }, true);
  window.addEventListener('load', fit);
  window.addEventListener('resize', fit);
  Array.prototype.forEach.call(document.images, function (img) { img.addEventListener('load', fit); });
  if (window.ResizeObserver && root) new ResizeObserver(function () { fit(); }).observe(root);
  setTimeout(fit, 30);
  setTimeout(fit, 400);
})();
"""

private const val READER_SCRIPT = """
(function () {
  document.addEventListener('click', function (event) {
    var link = event.target.closest && event.target.closest('a[href]');
    if (!link) return;
    event.preventDefault();
    window.WouahBridge.postMessage(JSON.stringify({ type: 'link', href: link.href, text: (link.innerText || '').slice(0, 200) }));
  }, true);
})();
"""

fun buildEmailDocument(html: String, dark: Boolean, reader: Boolean): String {
    val viewport = if (reader) "width=device-width, initial-scale=1, minimum-scale=0.25, maximum-scale=5, user-scalable=yes"
    else "width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no"
    // Mails are designed for white backgrounds: in dark mode the page is
    // inverted, then pictures are inverted back so they keep their colours.
    val darkCss = if (dark) """html { filter: invert(1) hue-rotate(180deg); background: #fff; }
       img, video, picture, [style*="background-image"] { filter: invert(1) hue-rotate(180deg); }""" else ""
    return """<!DOCTYPE html><html><head>
<meta charset="utf-8">
<meta name="viewport" content="$viewport">
<style>
  html, body { margin: 0; padding: 0; background: #fff; overflow-x: hidden; }
  body { overflow-x: hidden; -webkit-text-size-adjust: 100%; }
  #mailyo-root { transform-origin: 0 0; padding: 12px 14px; color: #1f2328;
                 font-family: sans-serif; font-size: 15px; line-height: 1.45;
                 overflow-wrap: break-word; }
  a { color: #0b6bcb; }
  #mailyo-root > p a, #mailyo-root > div > a { word-break: break-word; }
  img { max-width: 100%; height: auto; }
  img[data-mailyo-src] { display: none; }
  pre { white-space: pre-wrap; }
  blockquote { margin: 0 0 0 8px; padding-left: 10px; border-left: 3px solid rgba(127,127,127,.35); color: #57606a; }
  .gmail_quote, blockquote[type=cite], #divRplyFwdMsg, #divRplyFwdMsg ~ *, .yahoo_quoted,
  .moz-cite-prefix, .moz-cite-prefix ~ blockquote { display: none; }
  body.show-quotes .gmail_quote, body.show-quotes blockquote[type=cite],
  body.show-quotes #divRplyFwdMsg, body.show-quotes #divRplyFwdMsg ~ *,
  body.show-quotes .yahoo_quoted, body.show-quotes .moz-cite-prefix,
  body.show-quotes .moz-cite-prefix ~ blockquote { display: block; }
  $darkCss
</style></head><body><div id="mailyo-root">$html</div>
<script>${if (reader) READER_SCRIPT else FIT_SCRIPT}</script></body></html>"""
}

/** Ask before leaving the app; warn loudly when the link text lies about its target. */
fun confirmAndOpenLink(context: Context, ui: UiState, href: String, text: String = "") {
    val host = hostOf(href)
    if (host == null) { openLink(context, href); return }
    val shown = deceptiveLinkDomain(text, href)
    ui.showAlert(
        if (shown != null) "Lien suspect" else "Ouvrir ce lien ?",
        if (shown != null) "Le texte affiche « $shown » mais le lien mène à « $host ». C’est souvent un signe d’hameçonnage." else host,
        listOf(AlertButton("Annuler", cancel = true), AlertButton("Ouvrir", destructive = shown != null) { openLink(context, href) }),
    )
}

private class Bridge(val onMessage: (JSONObject) -> Unit) {
    @JavascriptInterface
    fun postMessage(data: String) {
        val json = runCatching { JSONObject(data) }.getOrNull() ?: return
        android.os.Handler(android.os.Looper.getMainLooper()).post { onMessage(json) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun mailWebView(context: Context, reader: Boolean, onMessage: (JSONObject) -> Unit, onNavigate: (String) -> Unit) = WebView(context).apply {
    setBackgroundColor(AColor.TRANSPARENT)
    settings.javaScriptEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
    settings.setSupportMultipleWindows(false)
    if (reader) {
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
    } else {
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
    }
    addJavascriptInterface(Bridge(onMessage), "WouahBridge")
    webViewClient = object : WebViewClient() {
        // Navigations not caught by the click script (forms, redirects) are links too.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            if (url.startsWith("about:") || url.startsWith("data:")) return false
            onNavigate(url)
            return true
        }
    }
}

/**
 * Faithful rendering of an HTML email (layout, images, tables, links), shown
 * in full. Wide newsletters can be opened in a zoomable full-screen reader.
 */
@Composable
fun HtmlMessageView(html: String, allowHistory: Boolean = true, blockImages: Boolean = false) {
    val context = LocalContext.current
    val ui = LocalUi.current
    val c = colors
    var height by remember { mutableIntStateOf(60) }
    var hasQuote by remember { mutableStateOf(false) }
    var shrunk by remember { mutableStateOf(false) }
    var quotesShown by remember { mutableStateOf(false) }
    var imagesAllowed by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf(false) }
    var reader by remember { mutableStateOf(false) }
    val dark = c.isDark && !original
    val prepared = remember(html, blockImages, imagesAllowed) { if (blockImages && !imagesAllowed) blockRemoteImages(html) else html to 0 }
    val document = remember(prepared.first, dark) { buildEmailDocument(prepared.first, dark, reader = false) }
    val onMessage by rememberUpdatedState { json: JSONObject ->
        if (json.optString("type") == "link") confirmAndOpenLink(context, ui, json.optString("href"), json.optString("text"))
        else {
            val h = json.optInt("height", 0)
            if (h > 0) height = h
            hasQuote = json.optBoolean("hasQuote")
            shrunk = json.optBoolean("shrunk")
        }
    }
    val webView = remember { mailWebView(context, false, { onMessage(it) }) { confirmAndOpenLink(context, ui, it) } }
    DisposableEffect(Unit) { onDispose { webView.destroy() } }
    val link = Type.caption.copy(color = c.link, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)

    Column {
        if (prepared.second > 0) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = Spacing.xs).clip(RoundedCornerShape(Radius.sm)).background(c.surfaceAlt)
                    .clickable { imagesAllowed = true }.padding(horizontal = Spacing.sm, vertical = Spacing.xs + 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs + 2.dp),
            ) {
                Icon(Icons.Outlined.HideImage, null, tint = c.textSecondary, modifier = Modifier.height(16.dp))
                Text("Images masquées pour votre vie privée", style = Type.caption, color = c.textSecondary, modifier = Modifier.weight(1f))
                Text("Afficher", style = link)
            }
        }
        Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(Radius.sm)).background(if (dark) Color.Black else Color.White)) {
            AndroidView(
                factory = { webView },
                update = { view ->
                    if (view.tag != document) {
                        view.tag = document
                        quotesShown = false
                        view.loadDataWithBaseURL(null, document, "text/html", "utf-8", null)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(Modifier.padding(top = Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            if (hasQuote && allowHistory) {
                Text(if (quotesShown) "Masquer l’historique" else "••• Historique", style = link, modifier = Modifier.clickable {
                    webView.evaluateJavascript("window.__mailyoToggleQuotes();", null)
                    quotesShown = !quotesShown
                })
            }
            if (shrunk) Text("Agrandir", style = link, modifier = Modifier.clickable { reader = true })
            if (c.isDark) Text(if (original) "Version sombre" else "Couleurs d’origine", style = link, modifier = Modifier.clickable { original = !original })
        }
    }

    if (reader) {
        Dialog(onDismissRequest = { reader = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { reader = false }) { Icon(Icons.Outlined.Close, "Fermer", tint = c.text) }
                    Text("Pincez pour zoomer", style = Type.bodySemibold, color = c.text)
                }
                Divider()
                val readerDoc = remember(prepared.first, dark) { buildEmailDocument(prepared.first, dark, reader = true) }
                AndroidView(
                    factory = { ctx ->
                        mailWebView(ctx, true, { onMessage(it) }) { confirmAndOpenLink(context, ui, it) }.apply {
                            setBackgroundColor(AColor.WHITE)
                            loadDataWithBaseURL(null, readerDoc, "text/html", "utf-8", null)
                        }
                    },
                    onRelease = { it.destroy() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
