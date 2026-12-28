import Foundation
import CryptoKit

enum ShortcutSigner {
    struct Response: Decodable {
        let success: Bool
        let file: SignedFile?
    }
    struct SignedFile: Decodable {
        let content_base64: String
        let format: String
        let signing_mode: String
        let size: Int
        let input_sha256: String
        let signed_sha256: String
    }
    static func digest(_ data: Data) -> String {
        SHA256.hash(data:data).map{String(format:"%02x",$0)}.joined()
    }
    static func sign(_ raw: Data, share: Bool) async throws -> URL {
        let filename=share ? "YouTube Transcript - Share.shortcut" : "YouTube Transcript.shortcut"
        var req=URLRequest(url:URL(string:"https://sign.shortcuty.app/api/v1/sign?response=json")!)
        req.httpMethod="POST"; req.httpBody=raw; req.timeoutInterval=90
        req.setValue("application/octet-stream",forHTTPHeaderField:"Content-Type")
        req.setValue(filename,forHTTPHeaderField:"X-Filename")
        let config=URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies=false; config.urlCache=nil
        let session=URLSession(configuration:config,delegate:NoRedirect(),delegateQueue:nil)
        defer { session.finishTasksAndInvalidate() }
        let (data,response)=try await Client.boundedData(session,request:req,limit:8*1024*1024)
        guard let http=response as? HTTPURLResponse,(200...299).contains(http.statusCode),data.count<=8*1024*1024 else { throw TranscriptError.malformed }
        let decoded=try JSONDecoder().decode(Response.self,from:data)
        guard decoded.success,let file=decoded.file,file.format=="AEA1",file.signing_mode=="anyone",
              let signed=Data(base64Encoded:file.content_base64),signed.count==file.size,
              signed.starts(with:Data("AEA1".utf8)),digest(raw)==file.input_sha256.lowercased(),
              digest(signed)==file.signed_sha256.lowercased() else { throw TranscriptError.malformed }
        let folder=FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString,isDirectory:true)
        try FileManager.default.createDirectory(at:folder,withIntermediateDirectories:true)
        let url=folder.appendingPathComponent(filename)
        try signed.write(to:url,options:.atomic)
        return url
    }
}
