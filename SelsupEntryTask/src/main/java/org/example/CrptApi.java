package org.example;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.Base64;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

@Service
public class CrptApi {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final RateLimiter rateLimiter;
    private final String baseUrl;

    public CrptApi(RestTemplate restTemplate,
                   ObjectMapper objectMapper,
                   @Value("${crptapi.base-url}") String baseUrl,
                   @Value("${crptapi.request-limit}") int requestLimit,
                   @Value("${crptapi.request-unit}") String unit) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl;
        this.rateLimiter = new RateLimiter(TimeUnit.valueOf(unit), requestLimit);
    }

    public ResponseEntity<String> createDocument(Document document, String signature, String pg, String token) throws Exception {
        rateLimiter.acquire();

        String productDocumentBase64 = Base64.getEncoder()
                .encodeToString(objectMapper.writeValueAsBytes(document));

        Map<String, Object> body = Map.of(
                "document_format", "MANUAL",
                "product_document", productDocumentBase64,
                "signature", signature,
                "type", "LP_INTRODUCE_GOODS"
        );

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

        return restTemplate.exchange(
                baseUrl + "?pg=" + pg,
                HttpMethod.POST,
                entity,
                String.class
        );
    }

    public static class Document {
        public String doc_id;
        public String doc_status;
        public String doc_type = "LP_INTRODUCE_GOODS";
        public String production_type = "self_produced";
        public Product[] products;

        public static class Product {
            public String certificate_document;
            public String certificate_document_number;
            public String certificate_document_date;
            public String tnved_code;
            public String uit_code;
            public String uitu_code;
        }
    }

    private static class RateLimiter {
        private final int requestLimit;
        private final AtomicInteger counter = new AtomicInteger(0);
        private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

        public RateLimiter(TimeUnit unit, int requestLimit) {
            this.requestLimit = requestLimit;
            long period = unit.toMillis(1);
            scheduler.scheduleAtFixedRate(() -> counter.set(0), period, period, TimeUnit.MILLISECONDS);
        }

        public void acquire() {
            while (true) {
                int current = counter.get();
                if (current < requestLimit) {
                    if (counter.compareAndSet(current, current + 1)) return;
                } else {
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }
                }
            }
        }
    }
}