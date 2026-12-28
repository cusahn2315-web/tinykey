import UIKit
import WebKit

/// Records from inside the keyboard. Audio APIs are unreliable in a keyboard process, but a keyboard can host a
/// WKWebView, and WebKit captures in processes of its own: `getUserMedia` in an invisible page, 16 kHz PCM back here.
/// The page is a constant string; it loads nothing and talks to nobody (its content policy forbids connections).
/// Technique and capture page adapted from Stephan Cilliers, github.com/stephancill/ios-keyboard-dictation (MIT).
final class WebMic: NSObject {
    var onAudio: (([Float]) -> Void)?
    var onEnded: ((String) -> Void)?       // ended by itself (interruption, failure): never after stop()

    private var isReady = false
    private var isCapturing = false
    private let webView: WKWebView
    private var heartbeat: Timer?
    private static let origin = URL(string: "https://tinykey.invalid/")!   // a secure origin that never resolves

    override init() {
        let configuration = WKWebViewConfiguration()
        configuration.allowsInlineMediaPlayback = true
        configuration.mediaTypesRequiringUserActionForPlayback = []
        configuration.websiteDataStore = .nonPersistent()
        webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 1, height: 1), configuration: configuration)
        super.init()
        configuration.userContentController.add(WeakHandler(self), name: "mic")
        webView.uiDelegate = self
        webView.navigationDelegate = self
        webView.alpha = 0.01                       // hidden or detached web views are throttled
        webView.isUserInteractionEnabled = false
        webView.accessibilityElementsHidden = true
    }

    /// The page must be in the keyboard's window to capture. Loading it does not touch the microphone.
    func attach(to view: UIView) {
        guard webView.superview !== view else { return }
        view.insertSubview(webView, at: 0)
        if !isReady { webView.loadHTMLString(Self.page, baseURL: Self.origin) }
    }

    /// Opens the microphone (as soon as the page is there, if it is still loading).
    func start() {
        guard !isCapturing else { return }
        isCapturing = true
        if isReady { open() }
    }

    private func open() {
        // If this process is suspended or dies, the page misses the heartbeat and closes the microphone itself.
        heartbeat?.invalidate()
        heartbeat = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            self?.webView.evaluateJavaScript("beat()")
        }
        webView.evaluateJavaScript("start(); 0") { [weak self] _, error in
            if let error { self?.ended("start: \(error.localizedDescription)") }
        }
    }

    func stop() {
        guard isCapturing else { return }
        isCapturing = false
        heartbeat?.invalidate()
        webView.evaluateJavaScript("stop(); 0")
    }

    private func ended(_ reason: String) {
        guard isCapturing else { return }
        isCapturing = false
        heartbeat?.invalidate()
        onEnded?(reason)
    }

    fileprivate func handle(_ body: Any) {
        guard let m = body as? [String: Any], let type = m["type"] as? String else { return }
        switch type {
        case "ready":
            isReady = true
            if isCapturing { open() }
        case "audio":
            guard isCapturing, let b64 = m["data"] as? String, let data = Data(base64Encoded: b64) else { return }
            onAudio?(data.withUnsafeBytes { $0.bindMemory(to: Int16.self).map { Float($0) / 32768 } })
        case "ended": ended(m["reason"] as? String ?? "unknown")
        default: break
        }
    }

    private static let page = """
    <!doctype html><html><head>
    <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'">
    </head><body><script>
    const post = m => window.webkit.messageHandlers.mic.postMessage(m);
    let last = performance.now(), halt = () => {};
    window.beat = () => { last = performance.now(); };
    window.stop = () => halt();
    window.start = async () => {
      let done = false, stream, context, source, node, sink, watchdog;
      const close = () => {
        if (done) return;
        done = true;
        clearInterval(watchdog);
        if (node) { node.onaudioprocess = null; node.disconnect(); }
        source?.disconnect(); sink?.disconnect();
        stream?.getTracks().forEach(t => t.stop());
        context?.close().catch(() => {});
      };
      const fail = reason => { if (!done) { close(); post({ type: 'ended', reason }); } };
      halt = close;
      last = performance.now();
      watchdog = setInterval(() => { if (performance.now() - last > 3000) fail('heartbeat'); }, 500);
      try {
        stream = await navigator.mediaDevices.getUserMedia({
          audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: true } });
        if (done) { stream.getTracks().forEach(t => t.stop()); return; }
        stream.getAudioTracks()[0].onended = () => fail('track ended');
        context = new AudioContext({ latencyHint: 'interactive' });
        await context.resume();
        if (done) { context.close().catch(() => {}); return; }
        node = context.createScriptProcessor(1024, 1, 1);
        sink = context.createGain(); sink.gain.value = 0;
        node.connect(sink); sink.connect(context.destination);
        source = context.createMediaStreamSource(stream); source.connect(node);
        context.onstatechange = () => { if (context.state !== 'running') fail('context ' + context.state); };
        const step = context.sampleRate / 16000;
        let pos = 0, sum = 0, n = 0;
        node.onaudioprocess = e => {
          const x = e.inputBuffer.getChannelData(0), out = new Int16Array(Math.ceil(x.length / step) + 1);
          let w = 0;
          for (const v of x) {
            sum += v; n++; pos++;
            if (pos >= step) { pos -= step; out[w++] = Math.max(-1, Math.min(1, sum / n)) * 32767; sum = 0; n = 0; }
          }
          if (w) post({ type: 'audio', data: btoa(String.fromCharCode(...new Uint8Array(out.buffer, 0, w * 2))) });
        };
      } catch (e) { fail(e.name + ': ' + e.message); }
    };
    post({ type: 'ready' });
    </script></body></html>
    """
}

extension WebMic: WKUIDelegate, WKNavigationDelegate {
    func webView(_ webView: WKWebView, requestMediaCapturePermissionFor origin: WKSecurityOrigin,
                 initiatedByFrame frame: WKFrameInfo, type: WKMediaCaptureType,
                 decisionHandler: @escaping (WKPermissionDecision) -> Void) {
        // iOS still applies the app's own microphone permission; this only skips the web page's extra question.
        decisionHandler(type == .microphone && isCapturing && origin.host == Self.origin.host ? .grant : .deny)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        isReady = false
        ended("web process ended")
        webView.loadHTMLString(Self.page, baseURL: Self.origin)
    }
}

/// WKUserContentController keeps its handlers alive; this one does not keep the microphone alive.
private final class WeakHandler: NSObject, WKScriptMessageHandler {
    weak var target: WebMic?
    init(_ target: WebMic) { self.target = target }
    func userContentController(_ c: WKUserContentController, didReceive message: WKScriptMessage) { target?.handle(message.body) }
}
