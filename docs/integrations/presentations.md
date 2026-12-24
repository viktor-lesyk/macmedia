# Presentation Integrations

MacMedia uses a **capability-based adapter architecture** (`PresentationAdapter`):

| App | Detection | Next / Prev | Start / End | Black / White | Slide # / Notes / Previews |
|---|---|---|---|---|---|
| **Google Slides** (Chrome) | Active Chrome tab URL contains `docs.google.com/presentation` | Yes (`→`/`←`) | `Cmd+Enter` / `Esc` | `B` / `W` | Phase 6 (requires optional Chrome helper or Slides API read-only; no OAuth needed for MVP navigation!) |
| **Microsoft PowerPoint** | Bundle ID `com.microsoft.Powerpoint` | Yes (`→`/`←`) | `Cmd+Shift+Enter` / `Esc` | `B` / `W` | Phase 6 (AppleScript) |
| **Apple Keynote** | Bundle ID `com.apple.iWork.Keynote` | Yes (`→`/`←`) | `Cmd+Opt+P` / `Esc` | `B` / `W` | Phase 6 (AppleScript) |
| **PDF (Preview / Acrobat)** | `com.apple.Preview`, `com.adobe.Reader` | Yes (`→`/`←` or `PageDown`/`PageUp`) | `Cmd+Shift+F` / `Esc` | N/A | N/A |
| **Canva** (Chrome) | URL contains `canva.com` | Yes (`→`/`←`) | `Cmd+Opt+P` / `Esc` | `B` (partial) | N/A |
| **Gamma** (Chrome) | URL contains `gamma.app` | Yes (`→`/`←`) | Best-effort | N/A | N/A |
| **LibreOffice Impress** | `org.libreoffice.script` | Yes (`→`/`←`) | `F5` / `Esc` | `B` / `W` | Phase 6 |
| **Generic Fallback** | Any frontmost app | Yes (`→`/`←`) | `Esc` | `B` / `W` | N/A |

All keyboard injection uses `CGEvent` on macOS and requires **System Settings → Privacy & Security → Accessibility** permission.
