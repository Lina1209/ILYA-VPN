# Development status

## Added in scaffold 0.1.0

- Android Gradle project configuration
- Kotlin and Jetpack Compose application entry screen
- Android manifest and VPN service declaration
- Explicitly non-functional VPN service integration shell

## Not implemented yet

- VPN engine selection and integration
- TUN file descriptor packet forwarding
- VLESS configuration parser and protocol support
- DNS and IPv6 leak protection
- Split tunneling
- Connection health checks and truthful connected/disconnected state
- Automated tests and device validation

Do not distribute this scaffold as a working VPN. The service shell intentionally stops without creating a tunnel.
