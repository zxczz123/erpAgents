package com.motoparts.erp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "erp.seed.enabled=false")
@ActiveProfiles("test")
class ErpApiIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void fullProcurementFlow() throws Exception {
        long supplierId = data(postJson("/api/suppliers/create", Map.of(
                "supplierCode", "SUP-IT-001",
                "name", "集成测试供应商",
                "contactPerson", "测试员",
                "phone", "13900000000",
                "creditRating", "A"))).get("id").asLong();

        long partId = data(postJson("/api/parts/create", Map.of(
                "partCode", "PART-IT-001",
                "name", "集成测试制动片",
                "model", "IT-100",
                "unit", "件",
                "purchasePrice", 128.50,
                "stockWarningValue", 10,
                "supplierId", supplierId,
                "category", "制动系统"))).get("id").asLong();

        assertThat(data(getJson("/api/parts/supplier/" + supplierId)).size()).isEqualTo(1);
        assertThat(data(getJson("/api/parts/search?name=集成测试制动片")).size()).isEqualTo(1);

        JsonNode inbound = data(postJson("/api/inventory/inbound?partId=" + partId
                + "&quantity=40&warehouseLocation=A-IT", Map.of()));
        assertThat(inbound.get("currentQuantity").asInt()).isEqualTo(40);

        JsonNode order = data(postJson("/api/orders/create", Map.of(
                "orderNumber", "PO-IT-001",
                "totalAmount", 514.00,
                "status", 0,
                "remark", "集成测试订单",
                "orderDetail", new Object[]{Map.of(
                        "partId", partId,
                        "quantity", 4,
                        "unitPrice", 128.50,
                        "remark", "前轮")})));
        long orderId = order.get("id").asLong();
        assertThat(order.get("orderDetail").size()).isEqualTo(1);

        JsonNode loaded = data(getJson("/api/orders/get/" + orderId));
        assertThat(loaded.get("orderDetail").get(0).get("partName").asText())
                .isEqualTo("集成测试制动片");

        JsonNode detailSearch = data(getJson("/api/orders/search-details?partName=集成测试"));
        assertThat(detailSearch.size()).isEqualTo(1);
        assertThat(detailSearch.get(0).get("orderNumber").asText()).isEqualTo("PO-IT-001");

        data(patchJson("/api/orders/update-status/" + orderId + "?status=1"));
        JsonNode stats = data(getJson("/api/orders/statistics"));
        assertThat(stats.get("totalOrders").asLong()).isEqualTo(1);
        assertThat(stats.get("statusCounts").get("1").asLong()).isEqualTo(1);

        JsonNode inboundAgain = data(postJson("/api/inventory/outbound?partId=" + partId
                + "&quantity=5", Map.of()));
        assertThat(inboundAgain.get("currentQuantity").asInt()).isEqualTo(35);
        assertThat(data(getJson("/api/inventory/warning")).size()).isEqualTo(0);
    }

    @Test
    void rejectsMismatchedTotalAmount() throws Exception {
        long partId = data(postJson("/api/parts/create", Map.of(
                "partCode", "PART-IT-002",
                "name", "集成测试滤芯",
                "purchasePrice", 45.00))).get("id").asLong();

        JsonNode response = postJson("/api/orders/create", Map.of(
                "orderNumber", "PO-IT-002",
                "totalAmount", 1.00,
                "orderDetail", new Object[]{Map.of(
                        "partId", partId,
                        "quantity", 2,
                        "unitPrice", 45.00)}));
        assertThat(response.get("code").asInt()).isEqualTo(400);
        assertThat(response.get("message").asText()).contains("totalAmount");
    }

    @Test
    void rejectsUnknownPart() throws Exception {
        JsonNode response = getJson("/api/parts/get/999999");
        assertThat(response.get("code").asInt()).isEqualTo(404);
    }

    private JsonNode postJson(String url, Object body) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST,
                new HttpEntity<>(objectMapper.writeValueAsString(body), headers), String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        return objectMapper.readTree(response.getBody());
    }

    private JsonNode patchJson(String url) {
        ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.PATCH,
                HttpEntity.EMPTY, String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        return read(response.getBody());
    }

    private JsonNode getJson(String url) {
        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        return read(response.getBody());
    }

    private JsonNode read(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (Exception ex) {
            throw new IllegalStateException("响应不是合法 JSON: " + body, ex);
        }
    }

    private JsonNode data(JsonNode response) {
        assertThat(response.get("code").asInt()).as(response.toString()).isEqualTo(200);
        return response.get("data");
    }
}
