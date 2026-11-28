import Foundation

/// The edge gateway base URL (ADR-0007): the `EDGE_BASE_URL` build setting reaches the app as the Info.plist key
/// `EdgeBaseURL`. Debug defaults to the local `wrangler dev` server (`http://localhost:8787`); Release has no
/// default and accepts `https` only. Without a usable URL nothing is sent and the gateway reports `.unavailable`.
enum EdgeConfiguration {
    static let infoPlistKey = "EdgeBaseURL"

    /// Cleartext is allowed only in Debug builds and only to the simulator's own host, matching the Debug-only
    /// ATS exception in `Config/Info-Debug.plist` (Android allows the same only in debug).
    static let insecureHosts: Set<String> = ["localhost", "127.0.0.1"]

    static var allowsInsecureLocalhost: Bool {
        #if DEBUG
        return true
        #else
        return false
        #endif
    }

    static func baseURL(bundle: Bundle = .main) -> String? {
        resolve(bundle.object(forInfoDictionaryKey: infoPlistKey) as? String, allowInsecureLocalhost: allowsInsecureLocalhost)
    }

    /// The trimmed base URL without trailing slashes, or `nil` when it is unset, unexpanded (`$(EDGE_BASE_URL)`),
    /// not an absolute http(s) URL, or cleartext where cleartext is not allowed.
    static func resolve(_ raw: String?, allowInsecureLocalhost: Bool) -> String? {
        var text = (raw ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        while text.hasSuffix("/") { text.removeLast() }
        guard !text.isEmpty, !text.contains("$("),
              let components = URLComponents(string: text),
              let scheme = components.scheme?.lowercased(),
              let host = components.host?.lowercased(), !host.isEmpty else { return nil }
        switch scheme {
        case "https":
            return text
        case "http" where allowInsecureLocalhost && insecureHosts.contains(host):
            return text
        default:
            return nil
        }
    }
}
