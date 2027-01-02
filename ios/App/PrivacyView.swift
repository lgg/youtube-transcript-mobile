import SwiftUI

struct PrivacyView: View {
    @Environment(\.locale) private var locale
    private var policy: [String] {
        let name=locale.languageCode=="ru" ? "privacy.ru" : "privacy"
        guard let url=Bundle.main.url(forResource:name,withExtension:"md",subdirectory:"Privacy"),
              let value=try? String(contentsOf:url,encoding:.utf8) else { return [] }
        return value.components(separatedBy:"\n\n").filter{!$0.isEmpty && !$0.hasPrefix("# ")}
    }
    var body: some View {
        ScrollView {
            VStack(alignment:.leading,spacing:16) {
                ForEach(Array(policy.enumerated()),id:\.offset) { _,section in
                    if section.hasPrefix("## ") {
                        Text(String(section.dropFirst(3)).trimmingCharacters(in:.whitespacesAndNewlines)).font(.headline).accessibilityAddTraits(.isHeader)
                    } else { Text(section.trimmingCharacters(in:.whitespacesAndNewlines)).font(.body) }
                }
            }.frame(maxWidth:680,alignment:.leading).padding()
        }.navigationTitle("Privacy").navigationBarTitleDisplayMode(.inline)
    }
}
