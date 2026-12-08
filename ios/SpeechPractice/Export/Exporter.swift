import SpeechCore
import UIKit
import WebKit

/// EXP-01..05: PDF, CSV and print. Files are written to a temporary folder (cleared each time) and leave the device
/// only through the system share sheet or printer the adult chooses.
enum Exporter {
    static func safeName(_ s: String) -> String {
        let cleaned = s.replacingOccurrences(of: "[^A-Za-z0-9-]+", with: "-", options: .regularExpression)
            .trimmingCharacters(in: CharacterSet(charactersIn: "-"))
        return cleaned.isEmpty ? "child" : cleaned
    }

    private static func dir() -> URL {
        let d = FileManager.default.temporaryDirectory.appendingPathComponent("exports", isDirectory: true)
        try? FileManager.default.removeItem(at: d)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }

    /// `text` goes with the file as the message (for example a setup code); `footer` is printed at the foot of every page.
    /// `landscape` turns the page sideways (certificates); an empty footer leaves the foot of the page blank.
    static func sharePdf(html: String, fileName: String, text: String? = nil, footer: String = ReportHtml.disclaimer, landscape: Bool = false,
                         onDone: @escaping (Bool) -> Void) {
        PdfMaker.make(html: html, footer: footer, landscape: landscape) { data in
            guard let data else { onDone(false); return }
            let url = dir().appendingPathComponent(fileName)
            do {
                try data.write(to: url, options: .completeFileProtection)
                var items: [Any] = [url]
                if let text { items.append(text) }
                share(items)
                onDone(true)
            } catch {
                onDone(false)
            }
        }
    }

    static func shareCsv(_ files: [(String, String)]) {
        let d = dir()
        var urls: [URL] = []
        for (name, text) in files {
            let url = d.appendingPathComponent(name)
            // A byte-order mark so spreadsheet apps read the en dash and accented letters correctly (one only, as the
            // shared spreadsheet code may already start with one).
            let marked = text.unicodeScalars.first == "\u{FEFF}" ? text : "\u{FEFF}" + text
            if (try? Data(marked.utf8).write(to: url, options: .completeFileProtection)) != nil { urls.append(url) }
        }
        if !urls.isEmpty { share(urls) }
    }

    static func print(html: String, jobName: String, footer: String = ReportHtml.disclaimer, landscape: Bool = false, onDone: @escaping (Bool) -> Void) {
        guard UIPrintInteractionController.isPrintingAvailable else { onDone(false); return }
        PdfMaker.make(html: html, footer: footer, landscape: landscape) { data in
            guard let data else { onDone(false); return }
            let info = UIPrintInfo(dictionary: nil)
            info.jobName = jobName
            info.outputType = .general
            if landscape { info.orientation = .landscape }
            let pc = UIPrintInteractionController.shared
            pc.printInfo = info
            pc.printingItem = data
            pc.present(animated: true) { _, _, _ in }
            onDone(true)
        }
    }

    /// A picture (PNG) through the share sheet, for example the weekly summary.
    static func shareImage(_ image: UIImage, fileName: String) {
        guard let png = image.pngData() else { return }
        let url = dir().appendingPathComponent(fileName)
        if (try? png.write(to: url, options: .completeFileProtection)) != nil { share([url]) } else { share([image]) }
    }

    /// Any file through the share sheet (AirDrop, Mail, Files): a profile file for moving children (Update Brief 4, 3.3).
    static func shareData(_ data: Data, fileName: String) -> Bool {
        let url = dir().appendingPathComponent(fileName)
        guard (try? data.write(to: url, options: .completeFileProtection)) != nil else { return false }
        share([url])
        return true
    }

    /// Plain text through the share sheet (mail, messages), for example a progress summary for the therapist.
    static func shareText(_ text: String) { share([text]) }

    private static func share(_ items: [Any]) {
        guard let top = topController() else { return }
        let vc = UIActivityViewController(activityItems: items, applicationActivities: nil)
        if let pop = vc.popoverPresentationController {
            pop.sourceView = top.view
            pop.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.midY, width: 0, height: 0)
            pop.permittedArrowDirections = []
        }
        top.present(vc, animated: true)
    }

    static func topController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let window = scenes.flatMap(\.windows).first(where: \.isKeyWindow) ?? scenes.first?.windows.first
        var vc = window?.rootViewController
        while let next = vc?.presentedViewController { vc = next }
        return vc
    }
}

/// Renders report HTML in an off-screen web view and paginates it to A4 with a footer on every page:
/// the disclaimer (EXP-03) and "Page n of m".
private final class PdfMaker: NSObject, WKNavigationDelegate {
    private static var active: Set<PdfMaker> = []
    private let web: WKWebView
    private let onDone: (Data?) -> Void
    private let footer: String
    private let landscape: Bool

    private init(footer: String, landscape: Bool, onDone: @escaping (Data?) -> Void) {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        web = WKWebView(frame: landscape ? CGRect(x: 0, y: 0, width: 842, height: 595) : CGRect(x: 0, y: 0, width: 595, height: 842), configuration: config)
        self.onDone = onDone
        self.footer = footer
        self.landscape = landscape
        super.init()
        web.navigationDelegate = self
    }

    static func make(html: String, footer: String = ReportHtml.disclaimer, landscape: Bool = false, onDone: @escaping (Data?) -> Void) {
        let m = PdfMaker(footer: footer, landscape: landscape, onDone: onDone)
        active.insert(m)
        m.web.loadHTMLString(html, baseURL: nil)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        // Give layout a moment to settle (fonts, SVG charts) before paginating.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { self.finish(self.render()) }
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { finish(nil) }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { finish(nil) }

    /// Never follow links out of the report.
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        decisionHandler(action.navigationType == .other ? .allow : .cancel)
    }

    private func finish(_ data: Data?) {
        onDone(data)
        PdfMaker.active.remove(self)
    }

    private func render() -> Data? {
        // A4 in points, upright or (certificates) sideways.
        let paper = landscape ? CGRect(x: 0, y: 0, width: 841.8, height: 595.2) : CGRect(x: 0, y: 0, width: 595.2, height: 841.8)
        let renderer = FooterRenderer()
        renderer.footerText = footer
        renderer.footerHeight = footer.isEmpty ? 0 : 40
        renderer.addPrintFormatter(web.viewPrintFormatter(), startingAtPageAt: 0)
        renderer.setValue(NSValue(cgRect: paper), forKey: "paperRect")
        renderer.setValue(NSValue(cgRect: footer.isEmpty ? paper.insetBy(dx: 28, dy: 28) : paper.insetBy(dx: 40, dy: 42)), forKey: "printableRect")
        let pages = renderer.numberOfPages
        guard pages > 0 else { return nil }
        let data = NSMutableData()
        UIGraphicsBeginPDFContextToData(data, paper, [kCGPDFContextCreator as String: "Speech Practice"])
        renderer.prepare(forDrawingPages: NSRange(location: 0, length: pages))
        for i in 0..<pages {
            UIGraphicsBeginPDFPage()
            renderer.drawPage(at: i, in: UIGraphicsGetPDFContextBounds())
        }
        UIGraphicsEndPDFContext()
        return data as Data
    }
}

private final class FooterRenderer: UIPrintPageRenderer {
    var footerText = ReportHtml.disclaimer

    override func drawFooterForPage(at pageIndex: Int, in footerRect: CGRect) {
        if footerText.isEmpty { return }
        let style = NSMutableParagraphStyle()
        style.alignment = .center
        let attrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: 8),
            .foregroundColor: UIColor.darkGray,
            .paragraphStyle: style,
        ]
        let text = footerText + "\nPage \(pageIndex + 1) of \(numberOfPages)"
        (text as NSString).draw(in: footerRect.insetBy(dx: 0, dy: 6), withAttributes: attrs)
    }
}
