# NIGHTMARE ORIGIN SYSTEM

Standalone Paper plugin for the owner-only DUONGZX control panel. It does not require a client mod.

## Target
- Paper 1.20.6+
- Java 21
- Maven

## Build
```bash
cd origin-system
mvn -B clean package
```
Output: `target/NightmareOriginSystem-0.1.0.jar`

## Install
1. Build the JAR and place it in the server's `plugins/` folder.
2. Start the server once to generate `plugins/NightmareOriginSystem/config.yml`.
3. Set `owner-uuid` to DUONGZX's exact Minecraft UUID. Access is denied until a valid UUID is configured.
4. Restart the server and run `/origin`.

## Current foundation
- Owner-only access checked against UUID.
- Dark red, neon purple and gold RGB GUI.
- Main control panel and navigable World / Seven Sins pages.
- Separate plugin, so the existing NightmareLink integration is not modified.

The first release is a GUI foundation. Persistent ownership records, editable territory/property data, treasury operations, organization management, entity tools and audit logs are subsequent implementation stages. No fake controls are exposed as completed features.
