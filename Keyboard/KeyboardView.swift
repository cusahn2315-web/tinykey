import SwiftUI

/// The extension's view: the shared keyboard face, driven by the keyboard model.
struct KeyboardView: View {
    @ObservedObject var model: KeyboardModel

    var body: some View {
        KeyboardUI(state: model.uiState, actions: model.actions)
    }
}
