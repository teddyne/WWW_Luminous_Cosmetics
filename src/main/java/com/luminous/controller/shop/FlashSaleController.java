package com.luminous.controller.shop;

import com.luminous.dto.FlashSaleSection;
import com.luminous.service.flashsale.FlashSaleCardBuilder;
import com.luminous.service.flashsale.FlashSaleService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import java.util.List;

@Controller
public class FlashSaleController {

    private final FlashSaleService flashSales;
    private final FlashSaleCardBuilder cardBuilder;

    public FlashSaleController(FlashSaleService flashSales, FlashSaleCardBuilder cardBuilder) {
        this.flashSales = flashSales;
        this.cardBuilder = cardBuilder;
    }

    @GetMapping("/flash-sale")
    public String page(Model model) {
        List<FlashSaleSection> sections = cardBuilder.buildSections(flashSales.showcaseSales());
        model.addAttribute("sections", sections);
        return "product/flash-sale";
    }
}
