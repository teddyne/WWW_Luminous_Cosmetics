package com.luminous.service.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class AiAdminContentService {

    private static final Logger log = LoggerFactory.getLogger(AiAdminContentService.class);

    private static final String SYSTEM_PROMPT = """
            Bạn là biên tập viên nội dung mỹ phẩm của shop Luminous. Viết tiếng Việt có dấu đầy đủ, văn phong chuyên nghiệp, gần gũi.
            Chỉ dùng thông tin sản phẩm được cung cấp, không tự bịa thành phần, công dụng hay con số không có trong dữ liệu.
            Trường nào không có dữ liệu thì viết dựa trên những gì đã có.
            Trả về đúng một JSON object, không thêm bất kỳ chữ nào ngoài JSON.""";

    private final ObjectProvider<ChatClient> adminClientProvider;
    private final ObjectMapper objectMapper;

    public AiAdminContentService(@Qualifier("adminAiChatClient") ObjectProvider<ChatClient> adminClientProvider,
                                 ObjectMapper objectMapper) {
        this.adminClientProvider = adminClientProvider;
        this.objectMapper = objectMapper;
    }

    public enum Mode {
        FULL, DETAIL_ONLY, REWRITE;

        public static Mode from(String value) {
            if (value == null) return FULL;
            return switch (value.trim().toLowerCase()) {
                case "detail" -> DETAIL_ONLY;
                case "rewrite" -> REWRITE;
                default -> FULL;
            };
        }
    }

    public record ProductInput(String name, String brand, String category, String ingredients,
                               String skinTypes, String benefits, String size, String price,
                               String currentDescription, String currentUsageInstructions) {}

    public record GeneratedContent(String descriptionHtml, String usageInstructions) {}

    private record AiContentJson(String shortDescription, String detailDescription,
                                 JsonNode benefits, JsonNode keyIngredients,
                                 JsonNode usageInstructions, String targetAudience,
                                 JsonNode notes, String seoTitle, String seoDescription,
                                 JsonNode keywords) {}

    public GeneratedContent generate(ProductInput input, Mode mode) {
        if (input == null || blank(input.name())) {
            throw new IllegalArgumentException("Bạn nhập tên sản phẩm trước đã nhé.");
        }
        if (mode == Mode.REWRITE && blank(input.currentDescription())) {
            throw new IllegalArgumentException("Chưa có nội dung để viết lại. Bạn chọn chế độ tạo toàn bộ nội dung nhé.");
        }
        ChatClient chatClient = adminClientProvider.getIfAvailable();
        if (chatClient == null) {
            throw new IllegalStateException("Trợ lý AI chưa được bật. Bạn kiểm tra lại cấu hình Gemini rồi thử lại nhé.");
        }
        AiContentJson content = parseJson(callWithRetry(chatClient, buildUserPrompt(input, mode)));
        GeneratedContent result = switch (mode) {
            case DETAIL_ONLY -> new GeneratedContent(paragraphsHtml(content.detailDescription()).trim(), null);
            case FULL, REWRITE -> {
                String usage = mode == Mode.REWRITE && blank(input.currentUsageInstructions())
                        ? null : blankToNull(usageText(content.usageInstructions()));
                yield new GeneratedContent(buildDescriptionHtml(content), usage);
            }
        };
        if (blank(result.descriptionHtml()) && result.usageInstructions() == null) {
            throw new IllegalStateException("AI không trả về nội dung, bạn bấm lại nút AI nhé.");
        }
        return result;
    }

    private String buildUserPrompt(ProductInput input, Mode mode) {
        StringBuilder data = new StringBuilder();
        append(data, "Tên", input.name());
        append(data, "Thương hiệu", input.brand());
        append(data, "Loại", input.category());
        append(data, "Thành phần", input.ingredients());
        append(data, "Da phù hợp", input.skinTypes());
        append(data, "Công dụng đã biết", input.benefits());
        append(data, "Dung tích / Màu", input.size());
        append(data, "Giá", blank(input.price()) ? null : input.price() + "đ");
        return switch (mode) {
            case DETAIL_ONLY -> data + "\nViết mô tả chi tiết cho sản phẩm trên, 2-3 đoạn, văn phong chuyên nghiệp. "
                    + "Trả về JSON: {\"detailDescription\": \"...\"}";
            case REWRITE -> data + "\nNội dung hiện tại:\n" + stripHtml(input.currentDescription())
                    + (blank(input.currentUsageInstructions()) ? ""
                    : "\nHướng dẫn sử dụng hiện tại:\n" + input.currentUsageInstructions())
                    + "\nViết lại nội dung trên theo phong cách chuyên nghiệp hơn, giữ nguyên mọi thông tin và ý nghĩa, "
                    + "không thêm công dụng hay thành phần mới. Trả về JSON đầy đủ các khóa: shortDescription, "
                    + "detailDescription, benefits, keyIngredients, usageInstructions, targetAudience, notes, "
                    + "seoTitle, seoDescription, keywords. Hướng dẫn sử dụng viết dạng các bước ngắn, mỗi bước một dòng.";
            case FULL -> data + "\nViết nội dung cho sản phẩm trên, trả về JSON với đúng các khóa sau: "
                    + "shortDescription (1 đoạn 2-3 câu), detailDescription (2-3 đoạn), benefits (3-6 gạch đầu dòng), "
                    + "keyIngredients (mỗi thành phần chính dạng \"Tên — giải thích ngắn\"), "
                    + "usageInstructions (3-5 bước ngắn, mỗi bước một dòng), targetAudience (1 đoạn), "
                    + "notes (2-4 lưu ý), seoTitle (tối đa 60 ký tự), seoDescription (tối đa 155 ký tự), "
                    + "keywords (5-8 từ khóa).";
        };
    }

    private String callWithRetry(ChatClient chatClient, String userPrompt) {
        RuntimeException lastError = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                String content = chatClient.prompt()
                        .system(SYSTEM_PROMPT)
                        .user(userPrompt)
                        .call()
                        .content();
                if (content == null || content.isBlank()) {
                    throw new IllegalStateException("AI không trả về nội dung.");
                }
                return content;
            } catch (RuntimeException e) {
                lastError = e;
                if (!isTransientGeminiError(e) || attempt == 3) break;
                sleep(attempt * 1000L);
            }
        }
        throw new IllegalStateException("AI viết nội dung thất bại, bạn thử lại nhé.", lastError);
    }

    private boolean isTransientGeminiError(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause.getClass().getSimpleName().equals("ServerException")) return true;
            String message = cause.getMessage();
            if (message != null && (message.contains("503") || message.contains("502") || message.contains("504")
                    || message.contains("UNAVAILABLE") || message.contains("RESOURCE_EXHAUSTED"))) return true;
        }
        return false;
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AI viết nội dung thất bại, bạn thử lại nhé.");
        }
    }

    private AiContentJson parseJson(String json) {
        String cleaned = extractJson(json);
        try {
            return objectMapper.readValue(cleaned, AiContentJson.class);
        } catch (Exception e) {
            String raw = json == null ? "" : json;
            log.warn("AI tra ve noi dung khong phai JSON ({}): {}", e.getMessage(),
                    raw.length() > 5000 ? raw.substring(0, 5000) : raw);
            throw new IllegalStateException("AI trả về nội dung không đúng định dạng, bạn bấm lại nút AI nhé.");
        }
    }

    private String extractJson(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.startsWith("```")) {
            text = text.replaceFirst("(?s)^```(?:json)?\\s*", "").replaceFirst("(?s)\\s*```$", "").trim();
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) return text.substring(start, end + 1);
        if (start < 0 && text.contains("\":")) return "{" + text + "}";
        return text;
    }

    private String usageText(JsonNode node) {
        if (node == null || node.isNull()) return null;
        if (node.isArray()) {
            List<String> steps = stringList(node);
            return steps.isEmpty() ? null : String.join("\n", steps);
        }
        return node.isTextual() ? node.asText() : node.toString();
    }

    private List<String> stringList(JsonNode node) {
        if (node == null || node.isNull()) return List.of();
        if (node.isArray()) {
            List<String> items = new ArrayList<>();
            node.forEach(item -> {
                if (item.isTextual() && !item.asText().isBlank()) items.add(item.asText());
            });
            return items;
        }
        if (node.isTextual() && !node.asText().isBlank()) return List.of(node.asText());
        return List.of();
    }

    private String buildDescriptionHtml(AiContentJson content) {
        StringBuilder html = new StringBuilder();
        html.append(paragraphsHtml(content.shortDescription()));
        html.append(paragraphsHtml(content.detailDescription()));
        List<String> benefits = stringList(content.benefits());
        if (!benefits.isEmpty()) {
            html.append("<h3>Công dụng</h3>\n<ul>\n");
            benefits.forEach(b -> html.append("<li>").append(escape(b)).append("</li>\n"));
            html.append("</ul>\n");
        }
        List<String> keyIngredients = stringList(content.keyIngredients());
        if (!keyIngredients.isEmpty()) {
            html.append("<h3>Thành phần nổi bật</h3>\n<ul>\n");
            keyIngredients.forEach(i -> html.append("<li>").append(escape(i)).append("</li>\n"));
            html.append("</ul>\n");
        }
        if (!blank(content.targetAudience())) {
            html.append("<h3>Đối tượng phù hợp</h3>\n").append(paragraphsHtml(content.targetAudience()));
        }
        List<String> notes = stringList(content.notes());
        if (!notes.isEmpty()) {
            html.append("<h3>Lưu ý</h3>\n<ul>\n");
            notes.forEach(n -> html.append("<li>").append(escape(n)).append("</li>\n"));
            html.append("</ul>\n");
        }
        List<String> keywords = stringList(content.keywords());
        if (!blank(content.seoTitle()) || !blank(content.seoDescription()) || !keywords.isEmpty()) {
            html.append("<h3>Thông tin SEO</h3>\n<p>");
            if (!blank(content.seoTitle())) {
                html.append("<strong>SEO Title:</strong> ").append(escape(content.seoTitle())).append("<br>\n");
            }
            if (!blank(content.seoDescription())) {
                html.append("<strong>SEO Description:</strong> ").append(escape(content.seoDescription())).append("<br>\n");
            }
            if (!keywords.isEmpty()) {
                html.append("<strong>Từ khóa:</strong> ").append(escape(String.join(", ", keywords)));
            }
            html.append("</p>\n");
        }
        return html.toString().trim();
    }

    private String paragraphsHtml(String text) {
        if (blank(text)) return "";
        StringBuilder html = new StringBuilder();
        for (String para : text.trim().split("\\n\\s*\\n")) {
            String line = para.replaceAll("\\s+", " ").trim();
            if (!line.isEmpty()) html.append("<p>").append(escape(line)).append("</p>\n");
        }
        return html.toString();
    }

    private void append(StringBuilder data, String label, String value) {
        if (!blank(value)) data.append(label).append(": ").append(value.trim()).append("\n");
    }

    private String stripHtml(String html) {
        return html.replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
    }

    private String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private boolean blank(String text) {
        return text == null || text.isBlank();
    }

    private String blankToNull(String text) {
        return blank(text) ? null : text.trim();
    }
}
