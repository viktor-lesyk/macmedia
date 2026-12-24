import Foundation
import ServiceManagement

@MainActor
public final class LoginItemManager: ObservableObject {
    @Published public var isEnabled: Bool = false

    public init() {
        refresh()
    }

    public func refresh() {
        isEnabled = (SMAppService.mainApp.status == .enabled)
    }

    public func setEnabled(_ enable: Bool) {
        do {
            if enable {
                try SMAppService.mainApp.register()
            } else {
                try SMAppService.mainApp.unregister()
            }
        } catch {
            // Requires running from inside an .app bundle.
        }
        refresh()
    }
}
