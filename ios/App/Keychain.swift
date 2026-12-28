import Foundation
import Security

enum Keys {
    static func query(_ p: Provider) -> [String:Any] {
        [kSecClass as String:kSecClassGenericPassword,kSecAttrService as String:"io.github.lgg.youtubetranscript",kSecAttrAccount as String:p.rawValue]
    }
    static func read(_ p: Provider) -> String {
        var q = query(p); q[kSecReturnData as String] = true; q[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary,&result) == errSecSuccess, let d = result as? Data else { return "" }
        return String(data:d,encoding:.utf8) ?? ""
    }
    static func save(_ p: Provider,_ key: String) -> Bool {
        let q = query(p)
        if key.isEmpty { let s = SecItemDelete(q as CFDictionary); return s == errSecSuccess || s == errSecItemNotFound }
        let d = Data(key.utf8)
        let status = SecItemUpdate(q as CFDictionary,[kSecValueData as String:d] as CFDictionary)
        if status == errSecSuccess { return true }
        if status != errSecItemNotFound { return false }
        var create = q; create[kSecValueData as String] = d; create[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        return SecItemAdd(create as CFDictionary,nil) == errSecSuccess
    }
}
