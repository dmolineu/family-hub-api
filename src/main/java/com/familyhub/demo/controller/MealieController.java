package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.MealieConfigResponse;
import com.familyhub.demo.dto.MealieRecipeDetailResponse;
import com.familyhub.demo.dto.MealieRecipeResponse;
import com.familyhub.demo.mealie.MealieService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The family's Mealie recipe box, read through this server so the token stays here. */
@RestController
@RequestMapping("/api/mealie")
@RequiredArgsConstructor
public class MealieController {
    private final MealieService mealieService;

    /**
     * Whether Mealie is set up, and where a browser opens it.
     *
     * @return the browser-side settings
     */
    @GetMapping("/config")
    public ResponseEntity<ApiResponse<MealieConfigResponse>> config() {
        return ResponseEntity.ok(new ApiResponse<>(mealieService.config(), ""));
    }

    /**
     * Searches Mealie's recipes by name.
     *
     * @param search what was typed; blank lists recipes by name
     * @return matching recipes
     */
    @GetMapping("/recipes")
    public ResponseEntity<ApiResponse<List<MealieRecipeResponse>>> search(
            @RequestParam(name = "search", required = false) String search) {
        return ResponseEntity.ok(new ApiResponse<>(mealieService.search(search), ""));
    }

    /**
     * One Mealie recipe with its ingredients.
     *
     * @param slug the recipe's slug
     * @return the recipe
     */
    @GetMapping("/recipes/{slug}")
    public ResponseEntity<ApiResponse<MealieRecipeDetailResponse>> recipe(@PathVariable String slug) {
        return ResponseEntity.ok(new ApiResponse<>(mealieService.recipe(slug), ""));
    }
}
