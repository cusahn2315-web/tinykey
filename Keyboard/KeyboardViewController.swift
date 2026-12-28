import Combine
import SwiftUI
import UIKit

final class KeyboardViewController: UIInputViewController {
    private let model = KeyboardModel.shared
    private var host: UIHostingController<KeyboardView>?
    private var height: NSLayoutConstraint?
    private var watch: AnyCancellable?

    override func viewDidLoad() {
        super.viewDidLoad()
        let host = UIHostingController(rootView: KeyboardView(model: model))
        host.view.backgroundColor = .clear
        host.view.translatesAutoresizingMaskIntoConstraints = false
        addChild(host)
        view.addSubview(host.view)
        NSLayoutConstraint.activate([
            host.view.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            host.view.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            host.view.topAnchor.constraint(equalTo: view.topAnchor),
            host.view.bottomAnchor.constraint(equalTo: view.bottomAnchor),
        ])
        host.didMove(toParent: self)
        self.host = host
        let height = view.heightAnchor.constraint(equalToConstant: KeyboardUI.height(letters: model.letters))
        height.priority = UILayoutPriority(999)
        height.isActive = true
        self.height = height
        watch = model.$letters.sink { [weak self] in self?.setHeight(letters: $0) }
    }

    private func setHeight(letters: Bool) {
        height?.constant = KeyboardUI.height(letters: letters, compact: traitCollection.verticalSizeClass == .compact)
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        model.appear(self)
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        setHeight(letters: model.letters)
        // The system's edge gestures otherwise hold back touches on the outer keys.
        view.window?.gestureRecognizers?.forEach { $0.delaysTouchesBegan = false }
    }

    override func viewWillTransition(to size: CGSize, with coordinator: UIViewControllerTransitionCoordinator) {
        super.viewWillTransition(to: size, with: coordinator)
        coordinator.animate(alongsideTransition: { _ in self.setHeight(letters: self.model.letters) })
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        model.disappear(self)
    }

    override func didReceiveMemoryWarning() {
        super.didReceiveMemoryWarning()
        model.memoryWarning()
    }

    override func textDidChange(_ textInput: UITextInput?) {
        super.textDidChange(textInput)
        model.fieldChanged()
    }
}

/// Key clicks, if the user has them on.
extension UIInputView: @retroactive UIInputViewAudioFeedback {
    public var enableInputClicksWhenVisible: Bool { true }
}
