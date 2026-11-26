# Start

Windows:

```powershell
.\gradlew.bat start
```

Linux:

```powershell
./gradlew start
```

# Credentials

Username: `demo`

Password: `demo123`


### Lint

Frontend lint: `.\gradlew.bat :frontend:lint`  
Backend lint: `.\gradlew.bat :backend:ktlintCheck`

# Anwendung läuft in
https://localhost:8443 (Publicly available entry point)

# Swagger-UI
https://localhost:8443/api/swagger-ui/index.html

# OpenApi Json im Browser
https://localhost:8443/api/v3/api-docs

# Keycloak admin console through the public WAF path
https://localhost:8443/admin/