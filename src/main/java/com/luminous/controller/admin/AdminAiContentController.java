package com.luminous.controller.admin;

import com.luminous.service.ai.AiAdminContentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/admin/products")
@Tag(name = "Admin - AI Content", description = "Viet noi dung san pham bang AI (ADMIN)")
public class AdminAiContentController {

    private final AiAdminContentService aiAdminContentService;

    public AdminAiContentController(AiAdminContentService aiAdminContentService) {
        this.aiAdminContentService = aiAdminContentService;
    }

    public record GenerateRequest(String mode, String name, String brand, String category,
                                  String ingredients, String skinTypes, String benefits,
                                  String size, String price,
                                  String currentDescription, String currentUsageInstructions) {}

    @Operation(summary = "Viet noi dung san pham bang AI", description = "Nhap sai: 400. AI chua bat / AI loi: 503.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Viet noi dung thanh cong"),
            @ApiResponse(responseCode = "400", description = "Thieu ten san pham hoac che do sai"),
            @ApiResponse(responseCode = "503", description = "AI chua bat hoac AI loi")
    })
    @PostMapping("/ai-content")
    public ResponseEntity<Map<String, Object>> generate(@RequestBody GenerateRequest request) {
        Map<String, Object> body = new HashMap<>();
        try {
            AiAdminContentService.Mode mode = AiAdminContentService.Mode.from(request.mode());
            AiAdminContentService.ProductInput input = new AiAdminContentService.ProductInput(
                    request.name(), request.brand(), request.category(), request.ingredients(),
                    request.skinTypes(), request.benefits(), request.size(), request.price(),
                    request.currentDescription(), request.currentUsageInstructions());
            AiAdminContentService.GeneratedContent content = aiAdminContentService.generate(input, mode);
            body.put("ok", true);
            body.put("descriptionHtml", content.descriptionHtml());
            if (content.usageInstructions() != null) {
                body.put("usageInstructions", content.usageInstructions());
            }
            return ResponseEntity.ok(body);
        } catch (IllegalArgumentException e) {
            body.put("ok", false);
            body.put("error", e.getMessage());
            return ResponseEntity.badRequest().body(body);
        } catch (IllegalStateException e) {
            // AI chua bat / AI loi: loi phia dich vu, khong phai loi nhap lieu -> 503.
            body.put("ok", false);
            body.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body);
        }
    }
}
