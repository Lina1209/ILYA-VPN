# ILYA VPN

**ILYA VPN — Lina1209 Mirror Studio**

An Android VPN client project focused on secure, transparent and reliable VPN connectivity.

## Project status

This repository is the starting point for the Android application. The initial source code and build configuration will be added in stages and reviewed before any release.

**Important:** The project is not yet a functioning VPN. A VPN service shell or a parsed server link does not prove that traffic is securely routed. A complete implementation requires a verified VPN engine, TUN-to-engine packet forwarding, DNS and IPv6 leak handling, connection-state verification, and device testing.

## Security principles

- Never commit VPN subscription links, UUIDs, private keys, passwords, signing keys, or other secrets.
- Keep server credentials out of source code and logs.
- Validate imported connection links before use.
- Do not claim that the app bypasses every restriction or is undetectable.
- Test DNS, IPv4, IPv6, reconnect, and traffic-routing behavior before calling a build production-ready.

## Planned components

- Android application shell and connection UI
- VPN permission and foreground-service lifecycle
- VLESS link parser with strict validation
- Verified VPN engine integration
- TUN packet forwarding
- DNS, IPv6, and split-tunneling safeguards
- Automated tests and release checklist

## Branding

ILYA VPN — Lina1209 Mirror Studio

## License

License and third-party notices will be added after the dependency and engine choices are finalized.

## Подготовка зависимости Xray

Перед локальной Android-сборкой скачайте закреплённую библиотеку и проверьте её контрольную сумму:

```bash
bash scripts/fetch-xray-aar.sh
```

Файл `app/libs/libv2ray.aar` намеренно не хранится в Git. CI загружает ту же версию автоматически и проверяет SHA-256 до компиляции.
