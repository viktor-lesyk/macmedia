# Presentation Integrations

MacMedia uses a **capability-based adapter architecture** (`PresentationAdapter`):

| App | Current Detection (MVP) | Next / Prev | Start / End | Black / White | Slide # / Notes / Previews |
|---|---|---|---|---|---|
| **Google Slides** (Chrome) | Frontmost bundle ID is a browser (`Chrome`, `Brave`, `Safari`, `Arc`) | `→` / `←` (`CGEvent`) | `Cmd+Enter` / `Esc` | `B` / `W` | Phase 6 |
| **Microsoft PowerPoint** | Bundle ID `com.microsoft.Powerpoint` | `→` / `←` (`CGEvent`) | `Cmd+Shift+Enter` / `Esc` | `B` / `W` | Phase 6 (AppleScript) |
| **Apple Keynote** | Bundle ID `com.apple.iWork.Keynote` | `→` / `←` (`CGEvent`) | `Cmd+Opt+P` / `Esc` | `B` / `W` | Phase 6 (AppleScript) |
| **PDF (Preview / Acrobat)** | `com.apple.Preview`, `com.adobe.Reader` | `→` / `←` (`CGEvent`) | `Cmd+Ctrl+F` / `Esc` | N/A | N/A |
| **Canva** (Chrome) | Frontmost browser fallback | `→` / `←` | `Cmd+Enter` / `Esc` | `B` (partial) | N/A |
| **Gamma** (Chrome) | Frontmost browser fallback | `→` / `←` | Best-effort | N/A | N/A |
| **LibreOffice Impress** | `org.libreoffice.script` | `→` / `←` | `F5` / `Esc` | `B` / `W` | Phase 6 |
| **Generic Fallback** | Any frontmost app | `→` / `←` | `Esc` | `B` / `W` | N/A |

All keyboard injection uses `CGEvent` on macOS and requires **System Settings → Privacy & Security → Accessibility** permission.

## Known Issues

1. **Ad-hoc updates invalidate macOS Accessibility TCC trust:**  
   Because `MacMedia.app` is currently ad-hoc signed, updating to a new release changes its code-signing hash. Even if **MacMedia** appears enabled in **System Settings → Privacy & Security → Accessibility**, macOS can silently drop `CGEvent` keystrokes until you **remove (`−`) and re-add (`+`)** `/Applications/MacMedia.app` (or toggle it OFF → ON).
2. **Focus required for Google Slides:**  
   `CGEvent` sends `→`/`←` to whichever app/tab currently has keyboard focus — if the Google Slides tab or presenter canvas isn't focused (e.g. YouTube tab or another app is focused), Slides won't advance. A dedicated Chrome `docs.google.com/presentation` AppleScript/JS adapter is planned next.
