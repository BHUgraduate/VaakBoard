import UIKit
import VaakCore

final class KeyboardViewController: UIInputViewController, KeyboardHost {
    private var controller: KeyboardController!
    private var canvas: KeyboardCanvasView!
    private var panelView: PanelView?
    private var heightConstraint: NSLayoutConstraint?
    private var lastFieldSignature = ""
    private lazy var haptic = UIImpactFeedbackGenerator(style: .light)

    private var dictionaryURL: URL? {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first?.appendingPathComponent("user_dictionary.tsv")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        let editor = SwiftEditor { [weak self] in self?.textDocumentProxy }
        controller = KeyboardFactory.shared.create(editor: editor, host: self, globe: needsInputModeSwitchKey, compatibleEditor: true)
        loadDictionary()

        canvas = KeyboardCanvasView()
        canvas.controller = controller
        canvas.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(canvas)
        NSLayoutConstraint.activate([
            canvas.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            canvas.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            canvas.topAnchor.constraint(equalTo: view.topAnchor),
            canvas.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])
        let h = view.heightAnchor.constraint(equalToConstant: 280)
        h.priority = UILayoutPriority(999)
        h.isActive = true
        heightConstraint = h
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        configureField(force: true)
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        let w = Float(view.bounds.width)
        guard w > 0 else { return }
        controller.setViewport(widthPt: w, screenHeightPt: Float(UIScreen.main.bounds.height), darkMode: traitCollection.userInterfaceStyle == .dark)
        applyChrome()
    }

    override func viewWillDisappear(_ animated: Bool) {
        controller.flush()
        saveDictionary()
        super.viewWillDisappear(animated)
    }

    override func textDidChange(_ textInput: UITextInput?) {
        configureField(force: false)
        let before = textDocumentProxy.documentContextBeforeInput ?? ""
        // Our own edits also arrive here; only a field that no longer matches what we composed means "someone else changed it".
        if !controller.isConsistent(textBefore: before) { controller.onExternalChange() }
    }

    // MARK: field traits

    private func configureField(force: Bool) {
        let p = textDocumentProxy
        var kind = "TEXT"
        if p.isSecureTextEntry == true { kind = "PASSWORD" }
        else {
            switch p.keyboardType ?? .default {
            case .emailAddress: kind = "EMAIL"
            case .URL: kind = "URL"
            case .numberPad, .decimalPad, .asciiCapableNumberPad, .numbersAndPunctuation: kind = "NUMBER"
            case .phonePad, .namePhonePad: kind = "PHONE"
            case .webSearch: kind = "SEARCH"
            default: kind = "TEXT"
            }
        }
        var enter = "RETURN"
        switch p.returnKeyType ?? .default {
        case .go: enter = "GO"
        case .search: enter = "SEARCH"
        case .send: enter = "SEND"
        case .next: enter = "NEXT"
        case .done: enter = "DONE"
        default: enter = "RETURN"
        }
        let signature = kind + "/" + enter
        if force || signature != lastFieldSignature {
            lastFieldSignature = signature
            controller.setFieldNamed(kind: kind, enter: enter, incognito: false)
        }
    }

    // MARK: persistence (extension container only; no shared storage, no network)

    private func loadDictionary() {
        guard let url = dictionaryURL, let text = try? String(contentsOf: url, encoding: .utf8) else { return }
        controller.loadDictionary(tsv: text)
    }

    private func saveDictionary() {
        guard let url = dictionaryURL else { return }
        try? controller.dictionaryTsv().write(to: url, atomically: true, encoding: .utf8)
    }

    // MARK: KeyboardHost

    func redraw() {
        canvas.refresh()
        applyChrome()
        syncPanel()
    }

    func advanceToNextKeyboard() { advanceToNextInputMode() }

    func feedback() { if hasFullAccess { haptic.impactOccurred() } }

    func dismiss() { dismissKeyboard() }

    private func applyChrome() {
        let h = CGFloat(controller.heightPt)
        if h > 0, abs((heightConstraint?.constant ?? 0) - h) > 0.5 { heightConstraint?.constant = h }
        view.backgroundColor = Colors.color(controller.palette.background)
    }

    private func syncPanel() {
        if controller.panel == "none" {
            panelView?.removeFromSuperview(); panelView = nil
            return
        }
        if panelView == nil {
            let pv = PanelView(controller: controller)
            pv.translatesAutoresizingMaskIntoConstraints = false
            view.addSubview(pv)
            NSLayoutConstraint.activate([
                pv.leadingAnchor.constraint(equalTo: view.leadingAnchor), pv.trailingAnchor.constraint(equalTo: view.trailingAnchor),
                pv.topAnchor.constraint(equalTo: view.topAnchor), pv.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            ])
            panelView = pv
            pv.rebuild()
        }
    }
}

enum Colors {
    static func color(_ v: Int32) -> UIColor {
        let u = UInt32(bitPattern: v)
        return UIColor(red: CGFloat((u >> 16) & 0xFF) / 255, green: CGFloat((u >> 8) & 0xFF) / 255,
                       blue: CGFloat(u & 0xFF) / 255, alpha: CGFloat((u >> 24) & 0xFF) / 255)
    }
}
