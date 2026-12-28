import UIKit
import WebKit

/// Records from inside the keyboard. Audio APIs are unreliable in a keyboard process, but a keyboard can host a
/// WKWebView, and WebKit captures in processes of its own: `getUserMedia` in an invisible page, 16 kHz PCM back here.
/// The page is a constant string; it loads nothing and talks to nobody (its content policy forbids connections).
/// Technique and capture page adapted from Stephan Cilliers, github.com/stephancill/ios-keyboard-dictation (MIT).
final class WebMic: NSObject {
    var onAudio: (([Float]) -> Void)?       // only between start() and stop()
    var onEnded: ((String) -> Void)?       // ended by itself (interruption, failure): never after stop()
    private(set) var opening = ""          // how the last start went: milliseconds until each step was done

    private var isReady = false            // the page is loaded
    private var isCapturing = false        // between start() and stop()
    private var isHeld = false             // stays open, muted, outside of that too
    private var isOpen = false             // the page was told to open the microphone ...
    private var isLive = false             // ... and has heard something since
    private var isMuted = false
    private var isSounding = false         // this take has begun to arrive
    private var wasHeld = false            // ... from a microphone that was open already
    private var take = 0
    private var startedAt = Date()
    private var openedAt = Date()
    private var webView: WKWebView
    private var heartbeat: Timer?
    private static let origin = URL(string: "https://tinykey.invalid/")!   // a secure origin that never resolves

    override init() {
        webView = Self.makeWebView()
        super.init()
        adopt()
    }

    private static func makeWebView() -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.allowsInlineMediaPlayback = true
        configuration.mediaTypesRequiringUserActionForPlayback = []
        configuration.websiteDataStore = .nonPersistent()
        return WKWebView(frame: CGRect(x: 0, y: 0, width: 1, height: 1), configuration: configuration)
    }

    private func adopt() {
        webView.configuration.userContentController.add(WeakHandler(self), name: "mic")
        webView.uiDelegate = self
        webView.navigationDelegate = self
        webView.alpha = 0.01                       // hidden or detached web views are throttled
        webView.isUserInteractionEnabled = false
        webView.accessibilityElementsHidden = true
    }

    /// Starts over with another page, after one that did not answer.
    func renew() {
        isCapturing = false
        close()
        let view = webView.superview
        webView.configuration.userContentController.removeAllScriptMessageHandlers()
        webView.removeFromSuperview()
        isReady = false
        isMuted = false
        webView = Self.makeWebView()
        adopt()
        if let view { attach(to: view) }
    }

    /// The page must be in the keyboard's window to capture. Loading it does not touch the microphone.
    func attach(to view: UIView) {
        guard webView.superview !== view else { return }
        view.insertSubview(webView, at: 0)
        if !isReady { webView.loadHTMLString(Self.page, baseURL: Self.origin) }
    }

    /// Opens the microphone (as soon as the page is there, if it is still loading), or unmutes one that is held open.
    func start() {
        guard !isCapturing else { return }
        isCapturing = true
        isSounding = false
        wasHeld = isLive
        startedAt = Date()
        take += 1
        if isLive { unmute(); return }
        if isOpen, Date().timeIntervalSince(openedAt) > 2 { close() }      // held, but it never got going
        if !isOpen, isReady { open() }
    }

    func stop() {
        guard isCapturing else { return }
        isCapturing = false
        if !isHeld { close() } else if isLive { mute() }
    }

    /// Keeps the microphone open between takes, so that the next one begins at once. It is muted meanwhile: iOS hands
    /// out silence and turns its microphone indicator off. If it ends in between, the next take opens it anew.
    func hold(_ on: Bool) {
        isHeld = on
        if !on, !isCapturing { close() }
        if on, !isOpen, isReady { open() }
    }

    private func open() {
        isOpen = true
        isLive = false
        openedAt = Date()
        // If this process is suspended or dies, the page misses the heartbeat and closes the microphone itself.
        heartbeat?.invalidate()
        heartbeat = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            self?.webView.evaluateJavaScript("beat()")
        }
        webView.evaluateJavaScript("start(); 0") { [weak self] _, error in
            if let error { self?.ended("start: \(error.localizedDescription)") }
        }
    }

    private func close() {
        guard isOpen else { return }
        isOpen = false
        isLive = false
        heartbeat?.invalidate()
        // After one that ended muted, the next often comes late or not at all on iOS 18. (Later versions do not need this,
        // and it lights the microphone indicator for a moment.)
        if #unavailable(iOS 26), isMuted { setMuted(false) }
        isMuted = false
        webView.evaluateJavaScript("stop(); 0")
    }

    private func mute() {
        webView.evaluateJavaScript("rest(true); 0")
        setMuted(true)
    }

    private func setMuted(_ on: Bool) {
        isMuted = on
        webView.setMicrophoneCaptureState(on ? .muted : .active)
    }

    private func unmute() {
        webView.evaluateJavaScript("rest(false); 0")
        setMuted(false)
        let current = take
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
            guard let self, self.take == current, self.isCapturing, !self.isSounding, self.isOpen else { return }
            TK.log("kbd", "the held microphone stayed silent")
            self.wasHeld = false
            self.close()
            self.open()
        }
    }

    private func ended(_ reason: String) {
        guard isOpen else { return }
        isOpen = false
        isLive = false
        heartbeat?.invalidate()
        guard isCapturing else { TK.log("kbd", "held mic ended: \(reason)"); return }
        isCapturing = false
        onEnded?(reason)
    }

    private func arrived(_ pcm: [Float]) {
        guard isCapturing else { return }
        if !isSounding {
            // Just unmuted, the microphone still hands out some silence. A new one gets a moment, too, but then it counts:
            // it may be a muted headset.
            if !pcm.contains(where: { $0 != 0 }), wasHeld || Date().timeIntervalSince(startedAt) < 0.3 { return }
            isSounding = true
        }
        onAudio?(pcm)
    }

    fileprivate func handle(_ body: Any) {
        guard let m = body as? [String: Any], let type = m["type"] as? String else { return }
        switch type {
        case "ready":
            isReady = true
            if isCapturing || isHeld { open() }
        case "audio":
            guard isOpen, let b64 = m["data"] as? String, let data = Data(base64Encoded: b64) else { return }
            if let at = m["at"] as? String {
                opening = at
                isLive = true
                if !isCapturing { mute() }
            }
            arrived(data.withUnsafeBytes { $0.bindMemory(to: Int16.self).map { Float($0) / 32768 } })
        case "ended": ended(m["reason"] as? String ?? "unknown")
        default: break
        }
    }

    private static let page = """
    <!doctype html><html><head>
    <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'">
    </head><body><script>
    const post = m => window.webkit.messageHandlers.mic.postMessage(m);
    let last = performance.now(), halt = () => {}, resting = false;
    window.beat = () => { last = performance.now(); };
    window.stop = () => halt();
    window.rest = on => { resting = on; };             // held open between two takes: nothing to pass on
    window.start = async () => {
      let done = false, asking = false, stream, context, source, node, sink, watchdog, retry;
      const began = performance.now(), at = {};
      const mark = k => { at[k] ??= Math.round(performance.now() - began); };
      const drop = () => {
        if (node) { node.onaudioprocess = null; node.disconnect(); }
        source?.disconnect(); sink?.disconnect();
        const old = context;
        if (old) old.onstatechange = null;
        source = node = sink = context = undefined;
        return old?.close().catch(() => {});
      };
      const close = () => {
        if (done) return;
        done = true;
        clearInterval(watchdog); clearTimeout(retry);
        if (stream || !asking) shut();         // still opening: once it is open
      };
      // The path first, then the microphone: the other way round (or both at once) the next getUserMedia hangs on
      // iOS 18. It takes a millisecond; whatever happens to the path, the microphone goes off.
      const shut = () => {
        const off = () => stream?.getTracks().forEach(t => t.stop());
        Promise.race([drop(), new Promise(r => setTimeout(r, 100))]).then(off, off);
      };
      const fail = reason => { if (!done) { close(); post({ type: 'ended', reason }); } };
      halt = close;
      resting = false;
      last = performance.now();
      watchdog = setInterval(() => { if (performance.now() - last > 3000) fail('heartbeat'); }, 500);

      let pos = 0, sum = 0, n = 0, out = [], heard = false, connected = 0;
      const hear = e => {
        if (resting) { out = []; return; }
        const x = e.inputBuffer.getChannelData(0), step = e.inputBuffer.sampleRate / 16000;
        // The first buffers can be empty: the microphone is not really open yet. (A muted one stays empty.)
        if (!heard && !x.some(v => v !== 0) && performance.now() - connected < 300) return;
        const first = !heard;
        heard = true;
        mark('sound');
        for (const v of x) {
          sum += v; n++; pos++;
          if (pos >= step) { pos -= step; out.push(Math.max(-1, Math.min(1, sum / n)) * 32767); sum = 0; n = 0; }
        }
        if (!first && out.length < 320) return;            // 20 ms at a time
        const bytes = new Uint8Array(new Int16Array(out).buffer);
        out = [];
        post({ type: 'audio', data: btoa(String.fromCharCode(...bytes)), ...(first && { at: JSON.stringify(at) }) });
      };
      // The way from the microphone to `hear`. Resolves when it runs.
      const build = async () => {
        context = new AudioContext({ latencyHint: 'interactive' });
        node = context.createScriptProcessor(512, 1, 1);
        sink = context.createGain(); sink.gain.value = 0;
        node.connect(sink); sink.connect(context.destination);
        await context.resume();
        mark('path');
      };
      const connect = () => {
        connected = performance.now();
        node.onaudioprocess = hear;
        source = context.createMediaStreamSource(stream); source.connect(node);
        const current = context;
        current.onstatechange = () => { if (current.state !== 'running') fail('context ' + current.state); };
      };
      const rebuild = async () => {
        drop();
        mark('rebuilt');
        await build();
        if (!done) connect();
      };
      try {
        // Both at once: the button is held down meanwhile, and nobody wants to wait for one after the other.
        asking = true;
        const asked = navigator.mediaDevices.getUserMedia({
          audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: true } });
        const built = build().catch(() => {});
        stream = await asked;
        mark('mic');
        if (done) { shut(); return; }
        stream.getAudioTracks()[0].onended = () => fail('track ended');
        // Opening the microphone changes the phone's audio setup, which the path may not survive: then make it anew.
        await Promise.race([built, new Promise(r => setTimeout(r, 100))]);
        if (done) return;
        if (context?.state === 'running') {
          connect();
          retry = setTimeout(() => { if (!done && !heard) rebuild().catch(e => fail(e.name + ': ' + e.message)); }, 400);
        } else {
          await rebuild();
        }
      } catch (e) {
        asking = false;
        if (done) shut(); else fail(e.name + ': ' + e.message);
      }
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
        decisionHandler(type == .microphone && (isCapturing || isHeld) && origin.host == Self.origin.host ? .grant : .deny)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        isReady = false
        isHeld = false                             // until the next appearance: it may have been the reason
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
