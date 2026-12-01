import UIKit
import Capacitor

class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        super.touchesBegan(touches, with: event)

        guard let window = touches.first?.window,
              let statusBarRect = window.windowScene?.statusBarManager?.statusBarFrame,
              let touchPoint = event?.allTouches?.first?.location(in: window) else { return }

        if statusBarRect.contains(touchPoint) {
            NotificationCenter.default.post(name: .capacitorStatusBarTapped, object: nil)
        }
    }
}
