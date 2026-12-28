import SwiftUI
import UIKit

/// Native switch semantics and accessibility, with a system-green on track.
/// Do not inherit the monochrome action tint from the surrounding navigation.
struct NativeSwitch<Label: View>: View {
    @Binding private var isOn: Bool
    private let label: Label

    init(isOn: Binding<Bool>, @ViewBuilder label: () -> Label) {
        _isOn = isOn
        self.label = label()
    }
    var body: some View {
        Toggle(isOn:$isOn) { label }
            .toggleStyle(.switch)
            .tint(Color(uiColor:.systemGreen))
    }
}

extension NativeSwitch where Label == Text {
    init(_ title: LocalizedStringKey, isOn: Binding<Bool>) {
        self.init(isOn:isOn) { Text(title) }
    }
}
