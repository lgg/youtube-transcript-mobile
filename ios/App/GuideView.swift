import SwiftUI
import UIKit

struct GuideView: View {
    var links: [MainDestination] = []
    var navigate: (MainDestination)->Void = {_ in}
    @AppStorage("guideMethod") private var method="direct"
    @AppStorage("containerLaunchURL") private var launch=""
    @State private var example=""
    @State private var testAuto=false
    @State private var testCopy=false
    @State private var testCallback=""
    @State private var testReturn=false
    @Environment(\.openURL) private var openURL
    @State private var copied=false
    @State private var signing=false
    @State private var confirmSigning=false
    @State private var shareShortcut=false
    @State private var signedURL: URL?
    @AppStorage("shortcutEmbeddedIcon") private var includeIcon=true
    @AppStorage("shortcutAutoProcess") private var autoProcess=false
    @State private var signingError=false
    private var launchURL: URL? { LaunchLink.container(launch) }
    private var testURL: URL? {
        guard let id=Video.parse(example) else { return nil }
        let callback=testCallback.trimmingCharacters(in:.whitespacesAndNewlines)
        guard callback.isEmpty || URL(string:callback) != nil else { return nil }
        let request=AutomationRequest(video:id,auto:testAuto,copy:testCopy,returnFocus:testReturn,success:callback.isEmpty ? nil : URL(string:callback))
        guard let guest=request.url() else { return nil }
        return method=="container" ? LaunchLink.container(launch,guest:guest) : guest
    }
    private var sharePrefix: String? {
        guard let url=launchURL else { return nil }
        return url.absoluteString + "&open-url="
    }
    func copy(_ text: String) { UIPasteboard.general.string=text; copied=true }
    private static func embeddedIcon() -> Data? {
        guard let url=Bundle.main.url(forResource:"ShortcutIcon",withExtension:"png"),
              let image=UIImage(contentsOfFile:url.path) else { return nil }
        let format=UIGraphicsImageRendererFormat()
        format.scale=1
        return UIGraphicsImageRenderer(size:CGSize(width:256,height:256),format:format).image { _ in
            image.draw(in:CGRect(x:0,y:0,width:256,height:256))
        }.pngData()
    }
    private func signShortcut() {
        let container=method=="container" ? launch : nil
        let share=shareShortcut
        let embed=includeIcon
        let automate=autoProcess
        signing=true; signedURL=nil
        Task {
            defer { signing=false }
            do {
                let png: Data? = embed ? Self.embeddedIcon() : nil
                let raw=try ShortcutBuilder.build(container:container,share:share,iconPNG:png,automate:automate)
                signedURL=try await ShortcutSigner.sign(raw,share:share)
            } catch { signingError=true }
        }
    }
    @ViewBuilder private var installationSection: some View {
        Section("Installation method") {
            Picker("Installation method",selection:$method) { Text("Direct / AltStore / SideStore / Feather").tag("direct"); Text("LiveContainer").tag("container") }.disabled(signing)
            Link(destination:URL(string:"https://lgg.github.io/youtube-transcript-mobile/#ios")!) { Label("Installation and updates",systemImage:"arrow.up.right.square") }
            Text("TestFlight and App Store distribution are not currently available.").font(.caption).foregroundStyle(.secondary)
        }
    }

    @ViewBuilder private var homeIconSection: some View {
        if method=="container" {
            Section("Home screen icon") {
                Text("In LiveContainer, hold the app, choose Add to Home Screen, then Copy Launch URL and Save App Icon.")
                TextField("LiveContainer launch URL",text:$launch).disabled(signing).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                Button { launch=UIPasteboard.general.string ?? "" } label: { Label("Paste",systemImage:"clipboard") }.disabled(signing)
                if let url=launchURL {
                    Button { copy(url.absoluteString) } label: { Label("Copy launch URL",systemImage:"doc.on.doc") }
                    Button { openURL(url) } label: { Label("Test launch",systemImage:"play.circle") }
                } else if !launch.isEmpty { Text("Invalid LiveContainer launch URL").foregroundStyle(.red) }
                Text("Create a shortcut using Open URLs, or LiveContainer’s Launch App action if available. Paste the copied URL and test it. Choose Add to Home Screen and select the saved icon.")
                Link(destination:URL(string:"https://livecontainer.github.io/docs/guides/add-to-home-screen")!) { Text("LiveContainer instructions") }
            }
        } else {
            Section("Home screen icon") { Text("A directly installed app already has a Home Screen icon. To create another, use Open App in Shortcuts and add it to the Home Screen.") }
        }
    }

    @ViewBuilder private var shareSection: some View {
        Section("Share from YouTube") {
            if method=="container" {
                Text("If LiveContainer appears in the share sheet, choose it and select YouTube Transcript. Otherwise create a shortcut using the following actions.")
                Text("Enable Show in Share Sheet and accept URLs or Text. Encode Shortcut Input for the URL query, build the guest URL, Base64 Encode it without line breaks, URL Encode that result, append it to the launch prefix and use Open URLs.")
                if let prefix=sharePrefix { Button { copy(prefix) } label: { Label("Copy launch prefix",systemImage:"doc.on.doc") } }
                Text("Fallback: copy Shortcut Input to the clipboard, then open the saved launch URL. A new YouTube link replaces the current one when automatic paste is enabled. Allow paste if prompted.")
            } else {
                Text("When retained during signing, the native share extension appears in Share. It uses public providers and can copy the full transcript. Use a Shortcut with Get YouTube Transcript to use your saved profile.")
                Text("Create a shortcut, enable Show in Share Sheet and accept URLs or Text. URL Encode Shortcut Input, append to the guest URL prefix, then use Open URLs.")
            }
            Button { copy("youtubetranscript://transcript?url=") } label: { Label("Copy guest URL prefix",systemImage:"doc.on.doc") }
            Link(destination:URL(string:"https://support.apple.com/guide/shortcuts/input-types-apd7644168e1/ios")!) { Text("Apple Shortcuts instructions") }
            Button { if let url=URL(string:"shortcuts://") { openURL(url) } } label: { Label("Open Shortcuts",systemImage:"arrow.up.right.square") }
            Text("Shortcuts must be signed for file import. These steps do not require a separate Apple signing account.")
                .font(.caption).foregroundStyle(.secondary)
        }
    }

    @ViewBuilder private var automationSection: some View {
        Section("Automation and return") {
            Text("For direct installation, use Get YouTube Transcript in Shortcuts. For LiveContainer, enable automatic deep links and configure a completion shortcut in Settings. Copy the full text only if desired.")
            Text("On iOS 18.2 or newer, try Get Current App before opening the guest and Open App after a successful callback. If it captures Shortcuts or cannot resume, choose a fixed return app in the completion shortcut instead. Test on your device.")
            Link(destination:URL(string:"https://github.com/lgg/youtube-transcript-mobile/blob/master/docs/automation.md")!) { Text("Automation guide") }
        }
    }

    @ViewBuilder private var shortcutSection: some View {
        Section("Ready-made shortcuts") {
            NativeSwitch("Automatically process shared video",isOn:$autoProcess).disabled(signing)
            Text("Enable automatic deep links in Settings first. The shortcut does not force the app to close.").font(.caption).foregroundStyle(.secondary)
            NativeSwitch("Include app icon (experimental)",isOn:$includeIcon).disabled(signing)
            Text("The icon is embedded in the shortcut before signing. iOS may ignore custom shortcut images for Home Screen icons. If signing or importing fails, turn this option off and regenerate.").font(.caption).foregroundStyle(.secondary)
            Button { shareShortcut=false; confirmSigning=true } label: { Label("Generate Home Screen shortcut",systemImage:"plus.app") }
                .disabled(signing || (method=="container" && launchURL==nil))
            Button { shareShortcut=true; confirmSigning=true } label: { Label("Generate Share Sheet shortcut",systemImage:"square.and.arrow.up") }
                .disabled(signing || (method=="container" && launchURL==nil))
            if signing { ProgressView("Signing shortcut…") }
            if let file=signedURL {
                ShareLink(item:file) { Label("Export signed shortcut",systemImage:"square.and.arrow.up") }
                Text("Save to Files, open the shortcut, and choose Add Shortcut. For a Home Screen icon, open its details and choose Add to Home Screen.")
                    .font(.caption).foregroundStyle(.secondary)
            }
            Text("Optional online signing by Shortcuty. Manual setup above works without it.")
                .font(.caption).foregroundStyle(.secondary)
        }
    }

    @ViewBuilder private var testSection: some View {
        Section("Test link forwarding") {
            TextField("YouTube link or video ID",text:$example).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
            NativeSwitch("Automatically process test link",isOn:$testAuto)
            NativeSwitch("Copy test result",isOn:$testCopy)
            NativeSwitch("Return to completion shortcut",isOn:$testReturn)
            TextField("Success callback URL (optional)",text:$testCallback).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
            if let url=testURL {
                Button { copy(url.absoluteString) } label: { Label("Copy test URL",systemImage:"doc.on.doc") }
                Button { openURL(url) } label: { Label("Test launch",systemImage:"play.circle") }
            }
        }
    }

    @ViewBuilder private var appIconSection: some View {
        Section("App icon") {
            if let imageURL=Bundle.main.url(forResource:"ShortcutIcon",withExtension:"png") {
                ShareLink(item:imageURL) { Label("Export app icon",systemImage:"square.and.arrow.up") }
            } else { Text("For LiveContainer, use Save App Icon in its app menu.") }
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                installationSection
                homeIconSection
                shareSection
                automationSection
                shortcutSection
                testSection
                appIconSection
            }.navigationTitle("Guide").toolbar {
                ToolbarItemGroup(placement:.navigationBarTrailing) { DestinationActions(destinations:links,open:navigate) }
            }
            .onChange(of:includeIcon) { _ in signedURL=nil }
            .onChange(of:autoProcess) { _ in signedURL=nil }
            .onChange(of:method) { _ in signedURL=nil }
            .onChange(of:launch) { _ in signedURL=nil }
            .alert("Copied",isPresented:$copied) { Button("OK",role:.cancel) {} }
            .confirmationDialog("Sign via Shortcuty?",isPresented:$confirmSigning,titleVisibility:.visible) {
                Button("Send and sign") { signShortcut() }
                Button("Cancel",role:.cancel) {}
            } message: { Text("The generated workflow, including your LiveContainer launch URL and container identifier if configured, will be sent to Shortcuty. No API keys, transcripts or video links are sent.") }
            .alert("Signing failed",isPresented:$signingError) { Button("OK",role:.cancel) {} } message: { Text("Try again or use the manual Shortcuts instructions.") }
        }
    }
}
