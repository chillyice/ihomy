import UIKit
import WebKit
@preconcurrency import CoreNFC

/// One reader is owned by a single WebContainerModel. Only the currently visible, authenticated
/// main frame can request an operation. Native code builds the URI from the configured origin.
@MainActor
final class TouchTagReader: NSObject, @preconcurrency NFCNDEFReaderSessionDelegate {
    private var reader: NFCNDEFReaderSession?
    private var pending: ((Any?, String?) -> Void)?
    private var current: (() -> Bool)?
    private var destination: URL?
    private var overwrite = false
    private var english = false
    private let origin = AppConfig.serverOrigin.absoluteString

    func cancel() { finish("cancelled") }

    func request(_ body: [String: Any], view: WKWebView, locale: String,
                 valid: @escaping () -> Bool, reply: @escaping (Any?, String?) -> Void) {
        guard let action = body["action"] as? String else { reply(nil, "Invalid action"); return }
        if action == "touchCancel" { cancel(); reply(["status": "ok"], nil); return }
        guard valid() else { reply(["status": "cancelled"], nil); return }
        let url = TouchLink.url(body["code"] as? String ?? "", origin: origin)
        if action == "touchPrint" || action == "touchShare" {
            guard let url else { reply(["status": "invalid"], nil); return }
            let rect = CGRect(x: view.bounds.midX, y: view.bounds.midY, width: 1, height: 1)
            if action == "touchPrint" {
                guard UIPrintInteractionController.isPrintingAvailable else {
                    reply(["status": "unsupported"], nil); return
                }
                let controller = UIPrintInteractionController.shared
                controller.printFormatter = view.viewPrintFormatter()
                let shown = UIDevice.current.userInterfaceIdiom == .pad
                    ? controller.present(from: rect, in: view, animated: true, completionHandler: nil)
                    : controller.present(animated: true, completionHandler: nil)
                reply(["status": shown ? "ok" : "failed"], nil)
            } else {
                guard var host = view.window?.rootViewController else { reply(["status": "failed"], nil); return }
                while let presented = host.presentedViewController { host = presented }
                let share = UIActivityViewController(activityItems: [url], applicationActivities: nil)
                share.popoverPresentationController?.sourceView = view
                share.popoverPresentationController?.sourceRect = rect
                host.present(share, animated: true)
                reply(["status": "ok"], nil)
            }
            return
        }
        guard NFCNDEFReaderSession.readingAvailable else { reply(["status": "unsupported"], nil); return }
        if action == "touchAvailable" { reply(["status": "ok"], nil); return }
        guard action == "touchRead" || (action == "touchWrite" && url != nil) else {
            reply(["status": "invalid"], nil); return
        }
        guard reader == nil else { reply(["status": "busy"], nil); return }
        current = valid
        pending = reply
        destination = action == "touchWrite" ? url : nil
        overwrite = body["overwrite"] as? Bool == true
        english = locale == "en"
        let session = NFCNDEFReaderSession(delegate: self, queue: .main, invalidateAfterFirstRead: false)
        session.alertMessage = english ? "Hold the top of your iPhone near one tag." : "将 iPhone 顶部靠近一张标签，保持不动。"
        reader = session
        session.begin()
    }

    private func finish(_ status: String, code: String? = nil, invalidate: Bool = true) {
        let session = reader
        let handler = pending
        reader = nil
        current = nil
        pending = nil
        destination = nil
        if invalidate {
            if status == "ok" {
                session?.alertMessage = english ? "Tag verified" : "已核对标签"
                session?.invalidate()
            } else {
                session?.invalidate(errorMessage: english ? "Return to ihomy to continue." : "请返回一碰即达查看提示。")
            }
        }
        var result = ["status": status]
        if let code { result["code"] = code }
        handler?(result, nil)
    }

    private func active(_ session: NFCNDEFReaderSession) -> Bool {
        guard session === reader else { return false }
        guard current?() == true else { cancel(); return false }
        return true
    }

    func readerSession(_ session: NFCNDEFReaderSession, didInvalidateWithError error: Error) {
        guard session === reader else { return }
        let code = (error as? NFCReaderError)?.code
        let status = code == .readerSessionInvalidationErrorUserCanceled ? "cancelled"
            : code == .readerSessionInvalidationErrorSessionTimeout ? "timeout" : "failed"
        finish(status, invalidate: false)
    }

    func readerSession(_ session: NFCNDEFReaderSession, didDetectNDEFs messages: [NFCNDEFMessage]) {
        guard active(session) else { return }
        guard destination == nil, messages.count == 1 else { finish("invalid"); return }
        read(messages.first)
    }

    private func read(_ message: NFCNDEFMessage?) {
        guard let records = message?.records, records.count == 1,
              let url = records[0].wellKnownTypeURIPayload(),
              let code = TouchLink.code(url.absoluteString, origin: origin) else {
            finish("invalid"); return
        }
        finish("ok", code: code)
    }

    func readerSession(_ session: NFCNDEFReaderSession, didDetect tags: [NFCNDEFTag]) {
        guard active(session) else { return }
        guard tags.count == 1, let tag = tags.first else {
            session.alertMessage = english ? "Use only one tag." : "请只靠近一张标签。"
            session.restartPolling()
            return
        }
        Task { @MainActor [weak self] in await self?.exchange(session, tag: tag) }
    }

    private func readTag(_ tag: NFCNDEFTag) async -> (NFCNDEFMessage?, Error?) {
        await withCheckedContinuation { result in
            tag.readNDEF { message, error in result.resume(returning: (message, error)) }
        }
    }

    // Resume on the main actor between NFC callbacks. Never write after an account or page change.
    private func exchange(_ session: NFCNDEFReaderSession, tag: NFCNDEFTag) async {
        guard active(session) else { return }
        let connectionError: Error? = await withCheckedContinuation { result in
            session.connect(to: tag) { error in result.resume(returning: error) }
        }
        guard active(session) else { return }
        guard connectionError == nil else { finish("removed"); return }
        let info: (NFCNDEFStatus, Int, Error?) = await withCheckedContinuation { result in
            tag.queryNDEFStatus { status, capacity, error in
                result.resume(returning: (status, capacity, error))
            }
        }
        guard active(session) else { return }
        let (status, capacity, statusError) = info
        guard statusError == nil, status != .notSupported else { finish("format"); return }
        let (existing, readError) = await readTag(tag)
        guard active(session) else { return }
        if let readError, (readError as? NFCReaderError)?.code != .ndefReaderSessionErrorZeroLengthMessage {
            finish("removed"); return
        }
        guard let destination else { read(existing); return }
        guard let record = NFCNDEFPayload.wellKnownTypeURIPayload(url: destination) else {
            finish("invalid"); return
        }
        let message = NFCNDEFMessage(records: [record])
        let occupied = existing?.records.contains { $0.typeNameFormat != .empty } == true
        if let block = TouchLink.writeBlock(writable: status == .readWrite, capacity: capacity,
                                           bytes: message.length, occupied: occupied, overwrite: overwrite) {
            finish(block); return
        }
        let writeError: Error? = await withCheckedContinuation { result in
            tag.writeNDEF(message) { error in result.resume(returning: error) }
        }
        guard active(session) else { return }
        guard writeError == nil else { finish("failed"); return }
        let (actual, error) = await readTag(tag)
        guard active(session) else { return }
        let verified = error == nil && actual?.records.count == 1 &&
            actual?.records.first?.wellKnownTypeURIPayload()?.absoluteString == destination.absoluteString
        finish(verified ? "ok" : "verify")
    }
}
