package pe.edu.upc.agroleak.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.upc.agroleak.alerts.application.AlertService;
import pe.edu.upc.agroleak.alerts.domain.model.AlertSeverity;
import pe.edu.upc.agroleak.alerts.domain.model.AlertType;
import pe.edu.upc.agroleak.devices.application.DeviceService;
import pe.edu.upc.agroleak.devices.domain.model.Device;
import pe.edu.upc.agroleak.devices.domain.model.DeviceStatus;
import pe.edu.upc.agroleak.devices.domain.model.DeviceType;
import pe.edu.upc.agroleak.farm.application.FarmService;
import pe.edu.upc.agroleak.farm.domain.model.Crop;
import pe.edu.upc.agroleak.farm.domain.model.CropStatus;
import pe.edu.upc.agroleak.farm.domain.model.Farm;
import pe.edu.upc.agroleak.farm.domain.model.Field;
import pe.edu.upc.agroleak.farm.domain.model.Sector;
import pe.edu.upc.agroleak.farm.domain.model.SectorStatus;
import pe.edu.upc.agroleak.iam.application.AuthService;
import pe.edu.upc.agroleak.iam.domain.repository.UserRepository;
import pe.edu.upc.agroleak.irrigation.application.ValveService;
import pe.edu.upc.agroleak.irrigation.domain.model.ValveAction;
import pe.edu.upc.agroleak.monitoring.application.ReadingService;
import pe.edu.upc.agroleak.monitoring.domain.model.SensorType;
import pe.edu.upc.agroleak.pests.application.PestObservationService;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dataset academico reproducible para la pre-final.
 *
 * Se activa unicamente con AGROLEAK demo-data-enabled=true. En produccion la
 * propiedad queda apagada por defecto y puede habilitarse temporalmente para
 * sembrar una base nueva.
 *
 * El seeder es idempotente a nivel de estructura principal: reutiliza el fundo,
 * campos, sectores, cultivos y nodos por nombre. Para evitar duplicar historicos
 * y eventos, solo genera telemetria/alertas/comandos cuando los nodos pre-final
 * aun no existen.
 */
@Component
@ConditionalOnProperty(prefix = "agroleak", name = "demo-data-enabled", havingValue = "true")
public class DemoDataLoader implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    private static final String FARM_NAME = "Fundo AgroLeak Demo";
    private static final String LEGACY_FARM_NAME = "AgroLeak Demo";

    private final AuthService auth;
    private final UserRepository users;
    private final FarmService farms;
    private final DeviceService devices;
    private final ReadingService readings;
    private final PestObservationService pests;
    private final ValveService valves;
    private final AlertService alerts;
    private final String email;
    private final String password;

    public DemoDataLoader(
            AuthService auth,
            UserRepository users,
            FarmService farms,
            DeviceService devices,
            ReadingService readings,
            PestObservationService pests,
            ValveService valves,
            AlertService alerts,
            @Value("${agroleak.demo.email:maestro@agroleak.local}") String email,
            @Value("${agroleak.demo.password:}") String password) {
        this.auth = auth;
        this.users = users;
        this.farms = farms;
        this.devices = devices;
        this.readings = readings;
        this.pests = pests;
        this.valves = valves;
        this.alerts = alerts;
        this.email = email;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(String... args) {
        var user = users.findByEmail(email).orElseGet(() -> {
            if (password == null || password.length() < 8) {
                throw new IllegalArgumentException("DEMO_PASSWORD requiere al menos 8 caracteres");
            }
            return auth.register("Maestro", "AgroLeak", email, password);
        });

        if (!user.isActive()) {
            log.warn("Demo seed omitido: usuario {} inactivo", email);
            return;
        }

        var previousContext = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                user.getId().toString(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))));
        SecurityContextHolder.setContext(context);

        try {
            Farm farm = ensureFarm();
            Field north = ensureField(farm, "Campo Norte", "12", "Zona norte del fundo - demostracion pre-final");
            Field south = ensureField(farm, "Campo Sur", "8", "Zona sur del fundo - demostracion pre-final");

            Sector s1 = ensureSector(north, "Sector 01");
            Sector s2 = ensureSector(north, "Sector 02");
            Sector s3 = ensureSector(north, "Sector 03");
            Sector s4 = ensureSector(south, "Sector 04");
            Sector s5 = ensureSector(south, "Sector 05");

            ensureCrop(s1, "Uva", "Red Globe", LocalDate.now().minusMonths(8));
            ensureCrop(s2, "Uva", "Thompson Seedless", LocalDate.now().minusMonths(7));
            ensureCrop(s3, "Palta", "Hass", LocalDate.now().minusYears(2));
            ensureCrop(s4, "Arandano", "Biloxi", LocalDate.now().minusMonths(11));
            ensureCrop(s5, "Esparrago", "UC 157", LocalDate.now().minusYears(1));

            SeedDevice d1 = ensureNode("Nodo IoT - Sector 01", s1);
            SeedDevice d2 = ensureNode("Nodo IoT - Sector 02", s2);
            SeedDevice d3 = ensureNode("Nodo IoT - Sector 03", s3);
            SeedDevice d4 = ensureNode("Nodo IoT - Sector 04", s4);
            SeedDevice d5 = ensureNode("Nodo IoT - Sector 05", s5);

            // Generamos el historico una sola vez por dataset para no duplicarlo
            // en cada reinicio del backend.
            if (d1.created() || d2.created() || d3.created() || d4.created() || d5.created()) {
                seedTelemetry(d1.device(), d2.device(), d3.device(), d4.device(), d5.device());
                seedBusinessEvents(d2.device(), d4.device());
            }

            log.info(
                    "AgroLeak pre-final demo ready: user={}, farmId={}, sectors=5, nodes=5",
                    email,
                    farm.getId());
        } finally {
            SecurityContextHolder.setContext(previousContext);
        }
    }

    private Farm ensureFarm() {
        var existing = farms.listFarms().stream()
                .filter(f -> f.getName().equals(FARM_NAME) || f.getName().equals(LEGACY_FARM_NAME))
                .findFirst();

        if (existing.isPresent()) {
            Farm farm = existing.get();
            if (!FARM_NAME.equals(farm.getName())
                    || farm.getAreaHectares().compareTo(new BigDecimal("20")) != 0
                    || !"Ica, Peru".equals(farm.getLocation())) {
                return farms.updateFarm(farm.getId(), FARM_NAME, "Ica, Peru", new BigDecimal("20"));
            }
            return farm;
        }

        return farms.createFarm(FARM_NAME, "Ica, Peru", new BigDecimal("20"));
    }

    private Field ensureField(Farm farm, String name, String area, String description) {
        return farms.listFields(farm.getId()).stream()
                .filter(field -> field.getName().equals(name))
                .findFirst()
                .map(field -> {
                    BigDecimal expected = new BigDecimal(area);
                    if (field.getAreaHectares().compareTo(expected) != 0
                            || !description.equals(field.getDescription())) {
                        return farms.updateField(field.getId(), name, expected, description);
                    }
                    return field;
                })
                .orElseGet(() -> farms.createField(farm.getId(), name, new BigDecimal(area), description));
    }

    private Sector ensureSector(Field field, String name) {
        return farms.listSectors(field.getId()).stream()
                .filter(sector -> sector.getName().equals(name))
                .findFirst()
                .map(sector -> {
                    if (sector.getAreaHectares().compareTo(new BigDecimal("4")) != 0
                            || sector.getStatus() != SectorStatus.ACTIVE) {
                        return farms.updateSector(sector.getId(), name, new BigDecimal("4"), SectorStatus.ACTIVE);
                    }
                    return sector;
                })
                .orElseGet(() -> farms.createSector(field.getId(), name, new BigDecimal("4"), SectorStatus.ACTIVE));
    }

    private Crop ensureCrop(Sector sector, String name, String variety, LocalDate plantedAt) {
        return farms.listCrops(sector.getId()).stream()
                .filter(crop -> crop.getName().equals(name) && variety.equals(crop.getVariety()))
                .findFirst()
                .orElseGet(() -> farms.createCrop(
                        sector.getId(),
                        name,
                        variety,
                        plantedAt,
                        CropStatus.GROWING));
    }

    private SeedDevice ensureNode(String name, Sector sector) {
        var existing = devices.findAll().stream()
                .filter(device -> name.equals(device.getName()) && sector.getId().equals(device.getSectorId()))
                .findFirst();

        if (existing.isPresent()) {
            Device device = existing.get();
            devices.markSeen(device.getId());
            return new SeedDevice(device, false);
        }

        Device device = devices.create(
                name,
                "Ica",
                DeviceType.GATEWAY,
                DeviceStatus.OFFLINE,
                95,
                "agroleak-edge-1.0",
                LocalDate.now().minusDays(30),
                sector.getId());
        devices.markSeen(device.getId());
        return new SeedDevice(device, true);
    }

    /**
     * 5 nodos x 12 snapshots x 4 variables = 240 lecturas.
     *
     * Los ultimos puntos de Sector 03 y 04 construyen los casos que se usan en
     * la demo: LOW_PRESSURE y LEAK respectivamente.
     */
    private void seedTelemetry(Device d1, Device d2, Device d3, Device d4, Device d5) {
        Instant end = Instant.now().minusSeconds(2);

        for (int point = 0; point < 12; point++) {
            Instant at = end.minusSeconds((11L - point) * 300L);
            double wave = Math.sin(point * 0.75) * 0.25;

            snapshot(d1, 20.8 + wave, 20.1 + wave * 0.85, 2.70 + wave * 0.08, 55 + wave * 2.0, at);
            snapshot(d2, 18.7 + wave, 18.2 + wave * 0.80, 2.50 + wave * 0.06, 61 + wave * 2.5, at);

            double pressure3 = point >= 9 ? 1.05 : 2.35 + wave * 0.05;
            snapshot(d3, 20.9 + wave, 20.6 + wave * 0.85, pressure3, 46 + wave * 2.0, at);

            double out4 = point >= 9 ? 15.8 + wave * 0.15 : 21.9 + wave * 0.75;
            snapshot(d4, 22.4 + wave, out4, 2.30 + wave * 0.05, 48 + wave * 2.0, at);

            snapshot(d5, 19.5 + wave, 19.1 + wave * 0.82, 2.60 + wave * 0.07, 53 + wave * 2.0, at);
        }
    }

    private void snapshot(Device device, double flowIn, double flowOut, double pressure, double soil, Instant at) {
        readings.recordSnapshot(
                device.getId(),
                Map.of(
                        SensorType.FLOW_IN, round(flowIn),
                        SensorType.FLOW_OUT, round(flowOut),
                        SensorType.PRESSURE, round(pressure),
                        SensorType.SOIL_MOISTURE, round(soil)),
                at);
    }

    private void seedBusinessEvents(Device sector02, Device sector04) {
        Instant now = Instant.now().minusSeconds(60);

        // Observacion de vision externa/simulada. No dispara alerta automaticamente
        // (2 < threshold 5); creamos una alerta LOW historica y la resolvemos para
        // dejar un caso atendido visible en el frontend.
        pests.create(
                sector02.getId(),
                2,
                0.82,
                null,
                now.minusSeconds(4 * 3600L),
                sector02.getSectorId(),
                "APHID");

        var pestAlert = alerts.createIfNotActive(
                sector02,
                AlertType.PEST_DETECTED,
                AlertSeverity.LOW,
                "Observacion de posible plaga registrada en Sector 02");
        if (pestAlert != null) {
            alerts.resolve(pestAlert.getId());
        }

        // Historial de actuacion manual en Sector 04. El nodo gateway puede actuar
        // como controlador de valvula en el MVP actual.
        var open = valves.request(sector04.getId(), ValveAction.OPEN);
        valves.confirm(open.getId(), true);

        var close = valves.request(sector04.getId(), ValveAction.CLOSE);
        valves.confirm(close.getId(), true);
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record SeedDevice(Device device, boolean created) {}
}
