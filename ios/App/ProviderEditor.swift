import SwiftUI
import UIKit

struct KeyEditor: View {
    let provider: Provider
    @State private var key = ""
    @State private var message = ""
    var onSave: () -> Void = {}
    var onDelete: () -> Void = {}
    var body: some View {
        VStack(alignment:.leading) {
            SecureField(Keys.read(provider).isEmpty ? LocalizedStringKey("Enter API key") : LocalizedStringKey("Replace saved key"),text:$key).textInputAutocapitalization(.never).autocorrectionDisabled()
            HStack { Button("Save") { if Keys.save(provider,key) { message="Saved"; key=""; onSave() } else { message="Keychain error" } }.disabled(key.isEmpty || key.utf8.count>4096 || !key.utf8.allSatisfy{ (33...126).contains($0) }); Button("Delete API key",role:.destructive) { if Keys.save(provider,"") { message="Removed"; key=""; onDelete() } else { message="Keychain error" } }.tint(.red) }.buttonStyle(.borderless)
            if !message.isEmpty { Text(LocalizedStringKey(message)).font(.caption) }
        }
    }
}

struct CustomProviderEditor: View {
    @State var profile: CustomProvider
    @ObservedObject var model: Model
    @Environment(\.dismiss) private var dismiss
    @State private var testInput=""
    @State private var testStatus=""
    @State private var testing=false
    @State private var token=""
    @State private var deleteConfirm=false
    @State private var testTask: Task<Void,Never>?
    private var existing: Bool { model.customProviders.contains{$0.id==profile.id} }
    private var key: String { token.isEmpty ? Keys.read(profile.provider) : token }
    private var valid: Bool { (try? profile.request(id:"dQw4w9WgXcQ",key:key)) != nil }
    @ViewBuilder private var endpointSection: some View {
        Section("Endpoint") {
            TextField("Name",text:$profile.name)
            TextField("https://server.example/transcript",text:$profile.endpoint).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
            Picker("Method",selection:$profile.method) { Text("GET").tag("GET"); Text("POST").tag("POST") }
            TextField("Parameter name",text:$profile.parameter).textInputAutocapitalization(.never).autocorrectionDisabled()
            NativeSwitch("Send video ID instead of URL",isOn:$profile.sendID)
            Text("HTTPS recommended. HTTP is limited to local addresses without credentials.").font(.caption).foregroundStyle(.secondary)
        }
    }

    @ViewBuilder private var responseSection: some View {
        Section("Response") {
            Picker("Format",selection:$profile.format) { Text("JSON").tag("json"); Text("Plain text").tag("text") }
            if profile.format=="json" {
                TextField("Response path (e.g. data.transcript)",text:$profile.responsePath).textInputAutocapitalization(.never).autocorrectionDisabled()
                TextField("Segment text field",text:$profile.textField).textInputAutocapitalization(.never).autocorrectionDisabled()
                TextField("Segment start field (seconds)",text:$profile.startField).textInputAutocapitalization(.never).autocorrectionDisabled()
                Text("Use an empty path for a root JSON string or array.").font(.caption).foregroundStyle(.secondary)
            }
        }
    }

    @ViewBuilder private var authenticationSection: some View {
        Section("Authentication") {
            TextField("Header (empty = no authentication)",text:$profile.authHeader).textInputAutocapitalization(.never).autocorrectionDisabled()
            if profile.requiresKey {
                NativeSwitch("Bearer token",isOn:$profile.bearer)
                SecureField(Keys.read(profile.provider).isEmpty ? LocalizedStringKey("Enter API key") : LocalizedStringKey("Replace saved key"),text:$token).textInputAutocapitalization(.never).autocorrectionDisabled()
            }
            if existing && !Keys.read(profile.provider).isEmpty {
                Button("Delete API key",role:.destructive) { if Keys.save(profile.provider,"") { token=""; testStatus="Removed"; model.keyRevision += 1 } else { testStatus="Keychain error" } }.tint(.red).disabled(testing)
            }
        }
    }

    @ViewBuilder private var testSection: some View {
        Section("Test connection") {
            TextField("YouTube link or video ID",text:$testInput).textInputAutocapitalization(.never).autocorrectionDisabled()
            Button("Test connection") {
                guard let id=Video.parse(testInput) else { return }
                testing=true; testStatus=""
                let p=profile, k=key
                testTask=Task {
                    defer { testing=false }
                    do {
                        let transcript=try await Client.fetch(p.provider,id:id,key:k,timeout:model.timeout,custom:p)
                        if !Task.isCancelled { testStatus="OK · \(transcript.plain.count)" }
                    } catch { if !Task.isCancelled { testStatus=model.describe(error) } }
                }
            }.disabled(!valid || Video.parse(testInput)==nil || testing)
            if testing { ProgressView() }
            if !testStatus.isEmpty { Text(LocalizedStringKey(testStatus)).font(.caption) }
        }
    }

    @ViewBuilder private var deleteSection: some View {
        if existing { Section { Button("Delete provider",role:.destructive) { deleteConfirm=true }.tint(.red) } }
    }

    var body: some View {
        NavigationStack {
            Form {
                endpointSection
                responseSection
                authenticationSection
                testSection
                deleteSection
            }.disabled(testing)
            .navigationTitle("Custom provider")
            .toolbar {
                ToolbarItem(placement:.cancellationAction) { Button("Cancel") { testTask?.cancel(); dismiss() } }
                ToolbarItem(placement:.confirmationAction) {
                    Button("Save") {
                        if !token.isEmpty && !Keys.save(profile.provider,token) { testStatus="Keychain error"; return }
                        model.saveCustom(profile); model.keyRevision += 1; dismiss()
                    }.disabled(!valid || testing)
                }
            }
            .confirmationDialog("Delete provider",isPresented:$deleteConfirm,titleVisibility:.visible) {
                Button("Delete provider and API key",role:.destructive) { if Keys.save(profile.provider,"") { model.deleteCustom(profile); dismiss() } else { testStatus="Keychain error" } }
            } message: { Text("This permanently removes the custom profile and its saved key. To keep them, remove the provider only from the active chain.") }
            .onDisappear { testTask?.cancel() }
        }
    }
}
