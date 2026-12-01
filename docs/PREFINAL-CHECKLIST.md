# AgroLeak - Checklist Pre-Final

## Backend oficial

Esta carpeta corresponde a la base seleccionada para la pre-final.

### Dataset demo esperado

- `Fundo AgroLeak Demo` - 20 ha - Ica, Peru.
- `Campo Norte` - 12 ha - Sectores 01, 02 y 03.
- `Campo Sur` - 8 ha - Sectores 04 y 05.
- 5 nodos IoT (`GATEWAY`), uno por sector.
- 5 cultivos.
- 240 lecturas historicas.
- Sector 03: `LOW_PRESSURE` activo (~1.05 bar).
- Sector 04: `LEAK` activo (~29% de diferencia de caudal).
- Sector 02: observacion de plaga + alerta `PEST_DETECTED` resuelta.
- Sector 04: historial OPEN/CLOSE confirmado.

## Umbrales oficiales de la demo

- Fuga: `>= 25%`.
- Flujo minimo para analisis: `>= 3 L/min` en backend.
- Presion normal: `1.2 - 4.5 bar`.
- Obstruccion: salida `<= 5 L/min` + presion `>= 3.2 bar`.

> Son valores de demostracion; requieren calibracion en piloto fisico.

## Local

1. PostgreSQL local:
   ```bash
   docker compose up -d
   ```
2. Variables opcionales:
   ```bash
   export DEMO_DATA_ENABLED=true
   export DEMO_EMAIL=maestro@agroleak.local
   export DEMO_PASSWORD='AgroLeakDemo2026!'
   ```
3. Pruebas:
   ```bash
   mvn clean test
   ```
4. Ejecutar:
   ```bash
   mvn spring-boot:run
   ```
5. Swagger:
   `http://localhost:8081/swagger-ui.html`

## Render / produccion

El seed permanece apagado por defecto.

Para sembrar una base nueva temporalmente:

```text
DEMO_DATA_ENABLED=true
DEMO_EMAIL=maestro@agroleak.local
DEMO_PASSWORD=<password-segura>
```

Reiniciar, comprobar los datos y volver a:

```text
DEMO_DATA_ENABLED=false
```

## Verificaciones antes de presentar

- Login demo funciona.
- Dashboard muestra 20 ha, 5 sectores y 5 nodos.
- Sector 04 muestra diferencia de caudal y alerta LEAK.
- Sector 03 muestra LOW_PRESSURE.
- Sector 02 muestra observacion de plaga atendida.
- Riego muestra comandos confirmados.
- Swagger abre.
- `/actuator/health` responde `UP`.
- Web y Mobile apuntan al mismo backend.
- Wokwi usa los mismos umbrales que el backend.
