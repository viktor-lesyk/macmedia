import SwiftUI

@main
struct MacMediaApp: App {
    @StateObject private var controller = AppController()

    var body: some Scene {
        MenuBarExtra {
            MenuBarView(controller: controller)
        } label: {
            Image(systemName: controller.isRunning ? "play.rectangle.on.rectangle.fill" : "play.slash")
                .help("MacMedia — \(controller.activeTrackSummary)")
        }
        .menuBarExtraStyle(.window)
    }
}
