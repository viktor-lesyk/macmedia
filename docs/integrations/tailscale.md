# Optional Tailscale Integration

Tailscale is **completely optional** — MacMedia works over normal home Wi-Fi with zero extra software.

When you want to:
- Control your MacBook on a **different Wi-Fi / mobile hotspot** or locked-down corporate/university network (where Bonjour mDNS / peer-to-peer LAN is blocked).
- Get **WireGuard end-to-end encryption** automatically over the WebSocket/HTTP transport.

## Setup

1. Install [Tailscale](https://tailscale.com) on your **MacBook** and **Pixel 6**, signed into the same tailnet.
2. Find your MacBook's Tailscale IP (`100.x.y.z`) or MagicDNS name (e.g. `macbook.tailnet-name.ts.net`).
3. In the MacMedia menu-bar popover, switch the displayed host address to the `100.x.y.z` Tailscale interface (or enter it manually in the Pixel 6 app under **Connect by IP / Tailscale**).
4. Pair once with the 6-digit code — the bearer token keeps working seamlessly whenever you switch between LAN and Tailscale!
