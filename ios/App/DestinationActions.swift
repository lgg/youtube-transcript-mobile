import SwiftUI

struct DestinationActions: View {
    let destinations:[MainDestination]
    let open:(MainDestination)->Void
    var body: some View {
        ForEach(destinations) { destination in
            Button { open(destination) } label: { Image(systemName:destination.icon) }
                .accessibilityLabel(LocalizedStringKey(destination.titleKey))
        }
    }
}
