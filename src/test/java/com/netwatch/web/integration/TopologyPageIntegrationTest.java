package com.netwatch.web.integration;

import com.netwatch.security.support.AuthenticatedApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@Import(AuthenticatedApiTestSupport.TestUsersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"netwatch.scheduler.enabled=false", "netwatch.metrics.scheduler.enabled=false", "netwatch.discovery.scheduler.enabled=false", "netwatch.system-metrics.scheduler.enabled=false", "netwatch.trigger.scheduler.enabled=false", "netwatch.notification.scheduler.enabled=false", "netwatch.security.bootstrap.enabled=false"})
class TopologyPageIntegrationTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("netwatch_topology_page_test").withUsername("test").withPassword("test");
    private static final String ADMIN = "netwatch-functional-test-admin";
    private static final String PASSWORD = "NetWatch-Functional-Test-2026!";
    @LocalServerPort private int port;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void shouldRedirectAnonymousToLogin() throws Exception {
        assertRedirect(new Browser().get("/topology"), "/login");
    }
    @Test
    void shouldRenderMapAndNavigation() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        HttpResponse<String> page = b.get("/topology");
        assertEquals(200, page.statusCode(), page.body());
        assertTrue(page.body().contains("id=\"network-map\""));
        assertTrue(page.body().contains("id=\"save-map\""));
        assertTrue(page.body().contains("id=\"delete-map\""));
        assertTrue(page.body().contains("href=\"/topology\""));
        assertTrue(b.get("/dashboard").body().contains("href=\"/topology\""));
    }
    @Test
    void shouldServeAssets() throws Exception {
        Browser b = new Browser();
        assertEquals(200,b.get("/css/topology.css").statusCode());
        HttpResponse<String> js = b.get("/js/topology.js");
        assertEquals(200,js.statusCode(),js.body());
        assertTrue(js.body().contains("network-map"));
    }
    @Test
    void shouldCreateSaveAndDeleteMapWithoutDeletingDevice() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        long deviceId = createDevice(b,"Map Fixture");
        long id = createMap(b,"Map CRUD");
        String path = "/api/topology/maps/" + id;
        HttpResponse<String> r = b.mutate(path,"PUT",layout("Renamed",0,deviceId,350,220));
        assertEquals(200,r.statusCode(),r.body());
        HttpResponse<String> saved = b.get(path);
        assertEquals(200,saved.statusCode(),saved.body());
        assertEquals("Renamed",com.jayway.jsonpath.JsonPath.<String>read(saved.body(),"$.name"));
        assertEquals(350,((Number)com.jayway.jsonpath.JsonPath.read(saved.body(),"$.nodes[0].x")).intValue());
        assertEquals(220,((Number)com.jayway.jsonpath.JsonPath.read(saved.body(),"$.nodes[0].y")).intValue());
        assertEquals(1,((Number)com.jayway.jsonpath.JsonPath.read(saved.body(),"$.revision")).intValue());
        assertEquals(204,b.mutate(path,"DELETE",null).statusCode());
        assertEquals(404,b.get(path).statusCode());
        assertEquals(200,b.get("/api/devices/"+deviceId).statusCode());
    }
    @Test
    void shouldRejectInvalidNodeAndStaleRevision() throws Exception {
        Browser b = new Browser(); b.login(ADMIN,PASSWORD);
        long deviceId = createDevice(b,"Map Revision Fixture");
        String path="/api/topology/maps/"+createMap(b,"Revision Fixture");
        assertEquals(400,b.mutate(path,"PUT",layout("Invalid",0,deviceId,-1,20)).statusCode());
        assertEquals(400,b.mutate(path,"PUT",layout("Invalid",0,Long.MAX_VALUE,20,20)).statusCode());
        HttpResponse<String> ok=b.mutate(path,"PUT",layout("Valid",0,deviceId,20,20));
        assertEquals(200,ok.statusCode(),ok.body());
        assertEquals(409,b.mutate(path,"PUT",layout("Stale",0,deviceId,25,20)).statusCode());
    }
    @Test
    void shouldAllowViewerReadOnly() throws Exception {
        Browser b = new Browser(); b.login(createUser("topology-viewer","ROLE_VIEWER"),PASSWORD);
        HttpResponse<String> page=b.get("/topology");
        assertEquals(200,page.statusCode(),page.body());
        assertFalse(page.body().contains("id=\"new-map\""));
        assertFalse(page.body().contains("id=\"new-link\""));
        assertEquals(200,b.get("/api/topology/maps").statusCode());
        assertEquals(403,b.mutate("/api/topology/maps","POST","{\"name\":\"Denied\"}").statusCode());
    }
    @Test
    void shouldAllowOperatorEditButNotDeleteMap() throws Exception {
        Browser b = new Browser(); b.login(createUser("topology-operator","ROLE_OPERATOR"),PASSWORD);
        HttpResponse<String> page=b.get("/topology");
        assertEquals(200,page.statusCode(),page.body());
        assertTrue(page.body().contains("id=\"new-map\""));
        assertFalse(page.body().contains("id=\"delete-map\""));
        long id=createMap(b,"Operator map");
        String path="/api/topology/maps/"+id;
        HttpResponse<String> r=b.mutate(path,"PUT","{\"name\":\"Operator renamed\",\"revision\":0,\"nodes\":[]}");
        assertEquals(200,r.statusCode(),r.body());
        assertEquals(403,b.mutate(path,"DELETE",null).statusCode());
    }
    @Test
    void shouldCreateAndDeleteRealLinkBetweenDiscoveredInterfaces() throws Exception {
        Browser b = new Browser(); b.login(ADMIN,PASSWORD);
        long a=createDevice(b,"Map Link A"), z=createDevice(b,"Map Link B");
        long ia=createInterface(a), iz=createInterface(z);
        String json="""
                {"name":"Map Test Link","linkType":"ETHERNET","sourceDeviceId":%d,"targetDeviceId":%d,"sourceInterfaceId":%d,"targetInterfaceId":%d}
                """.formatted(a,z,ia,iz);
        HttpResponse<String> r=b.mutate("/api/topology/links","POST",json);
        assertEquals(201,r.statusCode(),r.body());
        long id=((Number)com.jayway.jsonpath.JsonPath.read(r.body(),"$.id")).longValue();
        assertEquals(200,b.get("/api/topology/links/"+id+"/utilization").statusCode());
        assertEquals(204,b.mutate("/api/topology/links/"+id,"DELETE",null).statusCode());
    }
    @Test
    void shouldPersistDiagramEdgeWithoutCreatingMonitoredLink() throws Exception {
        Browser b = new Browser(); b.login(ADMIN,PASSWORD);
        long a=createDevice(b,"Diagram A"), z=createDevice(b,"Diagram B");
        String path="/api/topology/maps/"+createMap(b,"Diagram Fixture");
        String json="""
                {"name":"Diagram Fixture","revision":0,
                 "nodes":[{"deviceId":%d,"x":20,"y":20},{"deviceId":%d,"x":240,"y":20}],
                 "edges":[{"sourceDeviceId":%d,"targetDeviceId":%d,"name":"Planned cable"}]}
                """.formatted(a,z,z,a);
        HttpResponse<String> saved=b.mutate(path,"PUT",json);
        assertEquals(200,saved.statusCode(),saved.body());
        assertEquals("Planned cable",com.jayway.jsonpath.JsonPath.<String>read(b.get(path).body(),"$.edges[0].name"));
        HttpResponse<String> monitored=b.get("/api/topology/links?deviceId="+a);
        assertEquals(200,monitored.statusCode(),monitored.body());
        assertEquals(0,((Number)com.jayway.jsonpath.JsonPath.read(monitored.body(),"$.length()")).intValue());
        HttpResponse<String> removed=b.mutate(path,"PUT",layout("One node",1,a,40,40));
        assertEquals(200,removed.statusCode(),removed.body());
        assertEquals(0,((Number)com.jayway.jsonpath.JsonPath.read(removed.body(),"$.edges.length()")).intValue());
    }
    @Test
    void shouldRenderLiveTopologyControlsForAdmin() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        HttpResponse<String> page=b.get("/topology");
        assertEquals(200,page.statusCode(),page.body());
        for(String id:new String[]{"map-live","live-status","node-menu","run-rca","rca-window","open-lldp","lldp-form","preview-lldp","persist-lldp"})
            assertTrue(page.body().contains("id=\""+id+"\""),id);
        HttpResponse<String> incidents=b.get("/api/incidents/history?status=OPEN&limit=500&offset=0");
        assertEquals(200,incidents.statusCode(),incidents.body());
        assertTrue(com.jayway.jsonpath.JsonPath.read(incidents.body(),"$.items") instanceof java.util.List<?>);
    }
    @Test
    void shouldAllowViewerRcaButNotLldpDiscovery() throws Exception {
        Browser b=new Browser(); b.login(createUser("topology-live-viewer","ROLE_VIEWER"),PASSWORD);
        HttpResponse<String> page=b.get("/topology");
        assertEquals(200,page.statusCode(),page.body());
        assertTrue(page.body().contains("id=\"map-live\""));
        assertTrue(page.body().contains("id=\"run-rca\""));
        assertFalse(page.body().contains("id=\"open-lldp\""));
        HttpResponse<String> rca=b.get("/api/topology/rca?windowSeconds=60");
        assertEquals(200,rca.statusCode(),rca.body());
        assertEquals(60,((Number)com.jayway.jsonpath.JsonPath.read(rca.body(),"$.windowSeconds")).intValue());
        assertTrue(com.jayway.jsonpath.JsonPath.read(rca.body(),"$.groups") instanceof java.util.List<?>);
        assertEquals(403,b.mutate("/api/topology/discovery/lldp?sourceCheckId=1&targetCheckId=2&linkType=ETHERNET&persist=false","POST",null).statusCode());
    }
    @Test
    void shouldExposeLldpControlsToOperatorAndValidateRcaWindow() throws Exception {
        Browser b=new Browser(); b.login(createUser("topology-live-operator","ROLE_OPERATOR"),PASSWORD);
        HttpResponse<String> page=b.get("/topology");
        assertEquals(200,page.statusCode(),page.body());
        assertTrue(page.body().contains("id=\"open-lldp\""));
        assertFalse(page.body().contains("id=\"delete-map\""));
        assertEquals(400,b.get("/api/topology/rca?windowSeconds=0").statusCode());
    }

    private long createInterface(long id) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO network_interfaces(device_id,interface_index,name,speed_bps,admin_status,oper_status,last_polled_at)
                VALUES (?,1,'eth0',1000000000,'UP','UP',clock_timestamp()) RETURNING id
                """,Long.class,id);
    }
    private long createMap(Browser b,String name) throws Exception {
        HttpResponse<String> r=b.mutate("/api/topology/maps","POST","{\"name\":\""+name+"\"}");
        assertEquals(201,r.statusCode(),r.body());
        return ((Number)com.jayway.jsonpath.JsonPath.read(r.body(),"$.id")).longValue();
    }
    private String layout(String name,long revision,long deviceId,int x,int y) {
        return """
                {"name":"%s","revision":%d,"nodes":[{"deviceId":%d,"x":%d,"y":%d}]}
                """.formatted(name,revision,deviceId,x,y);
    }

    private long createDevice(Browser b, String name) throws Exception {
        HttpResponse<String> response = b.mutate("/api/devices", "POST", """
                {"name":"%s","host":"127.0.0.1","deviceType":"SERVER","enabled":true}
                """.formatted(name));
        assertEquals(201, response.statusCode(), response.body());
        Number id = com.jayway.jsonpath.JsonPath.read(response.body(), "$.id");
        return id.longValue();
    }

    private String createUser(String name, String role) {
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO users (username, email, password_hash, full_name, enabled)
                VALUES (?, ?, ?, ?, TRUE) RETURNING id
                """, Long.class, name, name + "@example.test", passwordEncoder.encode(PASSWORD), name);
        jdbcTemplate.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE name = ?", id, role);
        return name;
    }

    private void assertRedirect(HttpResponse<String> response, String path) {
        assertEquals(302, response.statusCode(), response.body());
        assertEquals(path, URI.create(response.headers().firstValue("Location").orElseThrow()).getPath());
    }

    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }
    private String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private final class Browser {
        private final HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(10)).build();
        HttpResponse<String> get(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(15)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
        }
        HttpResponse<String> mutate(String path, String method, String body) throws Exception {
            HttpResponse<String> csrf = get("/api/auth/csrf");
            assertEquals(200, csrf.statusCode(), csrf.body());
            String header = com.jayway.jsonpath.JsonPath.read(csrf.body(), "$.headerName");
            String token = com.jayway.jsonpath.JsonPath.read(csrf.body(), "$.token");
            return client.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(15))
                    .header(header, token).header("Content-Type", "application/json")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        }
        void login(String username, String password) throws Exception {
            HttpResponse<String> page = get("/login");
            assertEquals(200, page.statusCode(), page.body());
            Matcher input = Pattern.compile("<input\\b[^>]*\\bname=\"_csrf\"[^>]*>").matcher(page.body());
            assertTrue(input.find(), "CSRF input not found");
            Matcher value = Pattern.compile("\\bvalue=\"([^\"]+)\"").matcher(input.group());
            assertTrue(value.find(), "CSRF token not found");
            String body = "username=" + encode(username) + "&password=" + encode(password) + "&_csrf=" + encode(value.group(1));
            HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri("/login"))
                    .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
            assertRedirect(response, "/dashboard");
        }
    }
}
