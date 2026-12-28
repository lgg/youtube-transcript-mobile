import SwiftUI

/// The native tab item bridge may retain a title even when its SwiftUI
/// content changes to Image. Icon-only mode renders no title at all.
struct MainTabBar: View {
    let items: [MainBarItem]
    let select: (MainDestination) -> Void

    var body: some View {
        VStack(spacing:0) {
            Divider()
            HStack(spacing:0) {
                ForEach(items) { item in
                    Button { select(item.destination) } label: {
                        VStack(spacing:4) {
                            Image(systemName:item.destination.icon)
                                .font(.system(size:22,weight:item.isSelected ? .semibold : .regular))
                            if let label=item.visibleLabelKey {
                                Text(LocalizedStringKey(label)).font(.caption2)
                            }
                        }
                        .frame(maxWidth:.infinity,minHeight:49)
                        .contentShape(Rectangle())
                        .foregroundStyle(item.isSelected ? Color.primary : Color.secondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(LocalizedStringKey(item.accessibilityLabelKey))
                    .accessibilityAddTraits(item.isSelected ? .isSelected : [])
                }
            }
        }
        .background(.bar)
    }
}
