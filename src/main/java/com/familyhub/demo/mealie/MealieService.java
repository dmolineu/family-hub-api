package com.familyhub.demo.mealie;

import com.familyhub.demo.config.MealieProperties;
import com.familyhub.demo.dto.ClearCompletedResponse;
import com.familyhub.demo.dto.CreateRecipeRequest;
import com.familyhub.demo.dto.DuplicateMealSlotRequest;
import com.familyhub.demo.dto.ListCategoryOption;
import com.familyhub.demo.dto.ListDetailResponse;
import com.familyhub.demo.dto.ListItemResponse;
import com.familyhub.demo.dto.ListSummaryResponse;
import com.familyhub.demo.dto.MealBoardResponse;
import com.familyhub.demo.dto.MealDayResponse;
import com.familyhub.demo.dto.MealEntryRequest;
import com.familyhub.demo.dto.MealSlotEntryResponse;
import com.familyhub.demo.dto.MealSlotResponse;
import com.familyhub.demo.dto.MealieConfigResponse;
import com.familyhub.demo.dto.MealieRecipeDetailResponse;
import com.familyhub.demo.dto.MealieRecipeResponse;
import com.familyhub.demo.dto.MoveMealSlotRequest;
import com.familyhub.demo.dto.RecipeDetailResponse;
import com.familyhub.demo.dto.RecipeSummaryResponse;
import com.familyhub.demo.dto.RemoveMealSlotRequest;
import com.familyhub.demo.dto.SaveMealPlanRequest;
import com.familyhub.demo.dto.SaveMealPlanSlotRequest;
import com.familyhub.demo.dto.UpsertMealSlotRequest;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ConflictException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.exception.ServiceUnavailableException;
import com.familyhub.demo.mapper.MealMapper;
import com.familyhub.demo.model.ListCategoryDisplayMode;
import com.familyhub.demo.model.ListKind;
import com.familyhub.demo.model.MealCollisionMode;
import com.familyhub.demo.model.MealEntrySourceType;
import com.familyhub.demo.model.MealSlotRole;
import com.familyhub.demo.model.MealType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The family's Mealie server, as FamilyHub uses it: single source of truth for recipes,
 * meal plans, and the grocery shopping list. Every family on this server shares the one
 * Mealie instance (this server runs one household).
 */
@Slf4j
@Service
public class MealieService {
    /** The most recipes a quick search returns. */
    public static final int SEARCH_LIMIT = 20;

    /** The most recipes returned for full library browse. */
    public static final int LIBRARY_LIMIT = 500;

    /** Default target servings when adding a recipe to the meal planner (family of 5 + 1 extra). */
    public static final double DEFAULT_TARGET_SERVINGS = 6.0;

    /** Mealie's slugs: lower-case letters and digits joined by single hyphens. */
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final int SLUG_MAX_LENGTH = 200;

    private final MealieProperties properties;
    private final MealieClient client;

    /**
     * @param properties the server's Mealie settings
     * @param client     reads and writes Mealie's API
     */
    public MealieService(MealieProperties properties, MealieClient client) {
        this.properties = properties;
        this.client = client;
    }

    /** Whether Mealie is configured on this server. */
    public boolean isEnabled() {
        return enabled();
    }

    /**
     * Whether Mealie is set up on this server, and where a browser opens it.
     *
     * @return the browser-side settings; never the token
     */
    public MealieConfigResponse config() {
        if (!enabled()) {
            return new MealieConfigResponse(false, null, null);
        }
        return new MealieConfigResponse(true, webUrl(), recipeUrlPrefix());
    }

    /**
     * Recipes whose name matches, for linking a meal.
     *
     * @param query what was typed; blank lists recipes by name
     * @return at most {@link #SEARCH_LIMIT} recipes
     */
    public List<MealieRecipeResponse> search(String query) {
        requireEnabled();
        String trimmed = query == null ? "" : query.trim();
        return call(() -> client.search(trimmed, SEARCH_LIMIT)).stream()
                .map(r -> new MealieRecipeResponse(r.slug(), r.name(), recipeUrl(r.slug()), imageUrl(r.id(), r.hasImage())))
                .toList();
    }

    /**
     * One recipe with its ingredient lines (by Mealie slug).
     *
     * @param slug the recipe's Mealie slug
     * @return the recipe
     * @throws ResourceNotFoundException when Mealie has no such recipe
     */
    public MealieRecipeDetailResponse recipe(String slug) {
        String checked = normalizeSlug(slug);
        if (checked == null) {
            throw new BadRequestException("A Mealie recipe is needed.");
        }
        requireEnabled();
        MealieRecipe recipe = call(() -> client.recipe(checked))
                .orElseThrow(() -> new ResourceNotFoundException("Mealie recipe not found: " + checked));
        return new MealieRecipeDetailResponse(recipe.slug(), recipe.name(), recipeUrl(recipe.slug()),
                imageUrl(recipe.id(), recipe.hasImage()), recipe.ingredients(),
                recipe.onHandIngredients() == null ? List.of() : recipe.onHandIngredients());
    }

    // ==================== Unified Recipes ====================

    /** Lists all recipes in Mealie for FamilyHub's native Recipes library. */
    public List<RecipeSummaryResponse> listRecipes() {
        requireEnabled();
        return call(() -> client.search("", LIBRARY_LIMIT)).stream()
                .map(this::toRecipeSummary)
                .toList();
    }

    /** Loads full recipe detail from Mealie by UUID. */
    public RecipeDetailResponse getRecipeDetail(UUID id) {
        requireEnabled();
        MealieRecipe recipe = call(() -> client.recipe(id.toString()))
                .orElseThrow(() -> new ResourceNotFoundException("Recipe", id));
        return toRecipeDetail(recipe);
    }

    /** Imports a recipe URL into Mealie (used by Family Inbox #recipe emails). */
    public RecipeDetailResponse importRecipeByUrl(String url) {
        requireEnabled();
        String slug = call(() -> client.importRecipeByUrl(url));
        MealieRecipe recipe = call(() -> client.recipe(slug))
                .orElseThrow(() -> new ResourceNotFoundException("Mealie recipe not found after import: " + slug));
        return toRecipeDetail(recipe);
    }

    /** Creates a structured recipe in Mealie (used by Family Inbox fallback). */
    public RecipeDetailResponse createRecipe(CreateRecipeRequest request) {
        requireEnabled();
        String slug = call(() -> client.createRecipe(
                request.title().trim(),
                request.note(),
                request.ingredients(),
                request.instructions(),
                request.sourceUrl()));
        MealieRecipe recipe = call(() -> client.recipe(slug))
                .orElseThrow(() -> new ResourceNotFoundException("Mealie recipe not found after create: " + slug));
        return toRecipeDetail(recipe);
    }

    /** Deletes a recipe from Mealie by UUID (used by Family Inbox UNDO). */
    public void deleteRecipe(UUID id) {
        requireEnabled();
        call(() -> {
            client.deleteRecipe(id.toString());
            return null;
        });
    }

    // ==================== Unified Meal Plans (Two-Way Live) ====================

    /** Reads the 7-day meal board directly from Mealie's household meal planner. */
    public MealBoardResponse getMealBoard(LocalDate weekStartDate) {
        validateWeekStartDate(weekStartDate);
        requireEnabled();
        LocalDate endDate = weekStartDate.plusDays(6);
        List<MealieMealPlan> entries = call(() -> client.mealPlans(weekStartDate, endDate));
        return buildBoard(weekStartDate, entries);
    }

    /** Upserts one meal slot directly in Mealie's household meal planner. */
    public MealSlotResponse upsertMealSlot(UpsertMealSlotRequest request) {
        validateWeekStartDate(request.weekStartDate());
        requireEnabled();
        LocalDate targetDate = request.weekStartDate().plusDays(request.dayIndex());
        List<MealieMealPlan> dayEntries = call(() -> client.mealPlans(targetDate, targetDate));
        List<MealieMealPlan> slotEntries = matchingEntries(dayEntries, request.mealType());

        if (!slotEntries.isEmpty() && request.collisionMode() == null) {
            throw new ConflictException("This meal slot already has a planned meal.");
        }
        if (request.collisionMode() == MealCollisionMode.REPLACE_PRIMARY || slotEntries.isEmpty()) {
            for (MealieMealPlan existing : slotEntries) {
                call(() -> {
                    client.deleteMealPlan(existing.id());
                    return null;
                });
            }
            createMealPlanEntry(targetDate, mealTypeToEntryType(request.mealType()), request.primary(), request.note());
            if (request.extras() != null) {
                for (MealEntryRequest extra : request.extras()) {
                    createMealPlanEntry(targetDate, extraEntryType(request.mealType()), extra, null);
                }
            }
        } else if (request.collisionMode() == MealCollisionMode.ADD_AS_EXTRA) {
            if (request.primary() != null) {
                createMealPlanEntry(targetDate, extraEntryType(request.mealType()), request.primary(), request.note());
            }
            if (request.extras() != null) {
                for (MealEntryRequest extra : request.extras()) {
                    createMealPlanEntry(targetDate, extraEntryType(request.mealType()), extra, null);
                }
            }
        }

        List<MealieMealPlan> refreshed = call(() -> client.mealPlans(targetDate, targetDate));
        return toSlotResponse(request.weekStartDate(), request.dayIndex(), request.mealType(),
                matchingEntries(refreshed, request.mealType()));
    }

    /** Saves a batch of planned meals directly to Mealie. */
    public MealBoardResponse saveMealPlan(SaveMealPlanRequest request) {
        validateWeekStartDate(request.weekStartDate());
        requireEnabled();
        LocalDate endDate = request.weekStartDate().plusDays(6);
        List<MealieMealPlan> existing = call(() -> client.mealPlans(request.weekStartDate(), endDate));

        for (SaveMealPlanSlotRequest slotReq : request.slots()) {
            LocalDate date = request.weekStartDate().plusDays(slotReq.dayIndex());
            List<MealieMealPlan> matches = matchingEntries(
                    existing.stream().filter(e -> date.equals(e.date())).toList(),
                    slotReq.mealType());
            if (!matches.isEmpty()) {
                throw new ConflictException("Some meal slots are no longer empty.");
            }
        }

        for (SaveMealPlanSlotRequest slotReq : request.slots()) {
            LocalDate date = request.weekStartDate().plusDays(slotReq.dayIndex());
            createMealPlanEntry(date, mealTypeToEntryType(slotReq.mealType()), slotReq.primary(), slotReq.note());
            if (slotReq.extras() != null) {
                for (MealEntryRequest extra : slotReq.extras()) {
                    createMealPlanEntry(date, extraEntryType(slotReq.mealType()), extra, null);
                }
            }
        }
        return getMealBoard(request.weekStartDate());
    }

    /** Moves a planned meal slot directly in Mealie. */
    public MealBoardResponse moveMealSlot(MoveMealSlotRequest request) {
        validateWeekStartDate(request.sourceWeekStartDate());
        validateWeekStartDate(request.destinationWeekStartDate());
        requireEnabled();
        LocalDate srcDate = request.sourceWeekStartDate().plusDays(request.sourceDayIndex());
        LocalDate dstDate = request.destinationWeekStartDate().plusDays(request.destinationDayIndex());
        if (srcDate.equals(dstDate) && request.sourceMealType() == request.destinationMealType()) {
            return getMealBoard(request.destinationWeekStartDate());
        }
        List<MealieMealPlan> srcEntries = matchingEntries(
                call(() -> client.mealPlans(srcDate, srcDate)), request.sourceMealType());
        if (srcEntries.isEmpty()) {
            throw new ResourceNotFoundException("Meal slot not found");
        }
        copyEntriesToSlot(srcEntries, dstDate, request.destinationMealType(), request.collisionMode());
        for (MealieMealPlan src : srcEntries) {
            call(() -> {
                client.deleteMealPlan(src.id());
                return null;
            });
        }
        return getMealBoard(request.destinationWeekStartDate());
    }

    /** Duplicates a planned meal slot directly in Mealie. */
    public MealBoardResponse duplicateMealSlot(DuplicateMealSlotRequest request) {
        validateWeekStartDate(request.sourceWeekStartDate());
        validateWeekStartDate(request.destinationWeekStartDate());
        requireEnabled();
        LocalDate srcDate = request.sourceWeekStartDate().plusDays(request.sourceDayIndex());
        LocalDate dstDate = request.destinationWeekStartDate().plusDays(request.destinationDayIndex());
        List<MealieMealPlan> srcEntries = matchingEntries(
                call(() -> client.mealPlans(srcDate, srcDate)), request.sourceMealType());
        if (srcEntries.isEmpty()) {
            throw new ResourceNotFoundException("Meal slot not found");
        }
        copyEntriesToSlot(srcEntries, dstDate, request.destinationMealType(), request.collisionMode());
        return getMealBoard(request.destinationWeekStartDate());
    }

    /** Removes a planned meal slot directly from Mealie. */
    public MealBoardResponse removeMealSlot(RemoveMealSlotRequest request) {
        validateWeekStartDate(request.weekStartDate());
        requireEnabled();
        LocalDate targetDate = request.weekStartDate().plusDays(request.dayIndex());
        List<MealieMealPlan> matches = matchingEntries(
                call(() -> client.mealPlans(targetDate, targetDate)), request.mealType());
        for (MealieMealPlan mp : matches) {
            call(() -> {
                client.deleteMealPlan(mp.id());
                return null;
            });
        }
        return getMealBoard(request.weekStartDate());
    }

    // ==================== Unified Grocery Shopping List ====================

    /** Returns Mealie's household shopping list(s) as FamilyHub GROCERY list summaries. */
    public List<ListSummaryResponse> getGroceryLists() {
        requireEnabled();
        List<MealieShoppingListSummary> lists = call(client::shoppingLists);
        if (lists.isEmpty()) {
            MealieShoppingListSummary created = call(() -> client.createShoppingList("Groceries"));
            lists = List.of(created);
        }
        List<ListSummaryResponse> results = new ArrayList<>();
        for (MealieShoppingListSummary summary : lists) {
            Optional<MealieShoppingListDetail> detail = call(() -> client.shoppingList(summary.id()));
            int total = detail.map(d -> d.items().size()).orElse(0);
            int completed = detail.map(d -> (int) d.items().stream().filter(MealieShoppingItem::checked).count()).orElse(0);
            results.add(new ListSummaryResponse(parseUuid(summary.id()), summary.name(), ListKind.GROCERY, total, completed));
        }
        return results;
    }

    /** Checks whether {@code id} belongs to a Mealie shopping list. */
    public Optional<ListDetailResponse> findGroceryList(UUID id) {
        if (!enabled()) {
            return Optional.empty();
        }
        return call(() -> client.shoppingList(id.toString())).map(this::toListDetail);
    }

    /** Adds a single grocery item to a Mealie shopping list. */
    public ListItemResponse addGroceryItem(UUID listId, String text) {
        requireEnabled();
        MealieShoppingItem created = call(() -> client.addShoppingItem(listId.toString(), text.trim()));
        return toListItem(created);
    }

    /** Adds multiple grocery items to a Mealie shopping list. */
    public List<ListItemResponse> addGroceryItemsBulk(UUID listId, List<String> texts) {
        requireEnabled();
        List<ListItemResponse> added = new ArrayList<>();
        for (String text : texts) {
            if (text != null && !text.isBlank()) {
                added.add(addGroceryItem(listId, text));
            }
        }
        return added;
    }

    /** Updates a grocery item's text and checked status in Mealie. */
    public ListItemResponse updateGroceryItem(UUID listId, UUID itemId, String text, boolean completed) {
        requireEnabled();
        MealieShoppingItem updated = call(() -> client.updateShoppingItem(
                itemId.toString(), listId.toString(), text.trim(), completed));
        return toListItem(updated);
    }

    /** Deletes one grocery item from Mealie. */
    public void deleteGroceryItem(UUID itemId) {
        requireEnabled();
        call(() -> {
            client.deleteShoppingItem(itemId.toString());
            return null;
        });
    }

    /** Removes all checked items from a Mealie shopping list. */
    public ClearCompletedResponse clearCompletedGroceryItems(UUID listId) {
        requireEnabled();
        MealieShoppingListDetail detail = call(() -> client.shoppingList(listId.toString()))
                .orElseThrow(() -> new ResourceNotFoundException("List", listId));
        int removed = 0;
        for (MealieShoppingItem item : detail.items()) {
            if (item.checked()) {
                call(() -> {
                    client.deleteShoppingItem(item.id());
                    return null;
                });
                removed++;
            }
        }
        return new ClearCompletedResponse(removed);
    }

    // ==================== Helpers ====================

    /**
     * Checks a Mealie recipe slug from a request.
     *
     * @param value the slug as sent
     * @return the trimmed slug, or null when blank (no link)
     * @throws BadRequestException when it is not in Mealie's slug shape
     */
    public static String normalizeSlug(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > SLUG_MAX_LENGTH || !SLUG.matcher(trimmed).matches()) {
            throw new BadRequestException("A Mealie recipe link must be the recipe's slug, like 'fish-tacos'.");
        }
        return trimmed;
    }

    private RecipeSummaryResponse toRecipeSummary(MealieRecipeSummary r) {
        return new RecipeSummaryResponse(
                parseUuid(r.id() != null && !r.id().isBlank() ? r.id() : r.slug()),
                r.name(),
                imageUrl(r.id(), r.hasImage()),
                false,
                r.tags() == null ? List.of() : r.tags(),
                r.updatedAt() != null ? r.updatedAt() : LocalDateTime.now(),
                r.slug());
    }

    private RecipeDetailResponse toRecipeDetail(MealieRecipe r) {
        return new RecipeDetailResponse(
                parseUuid(r.id() != null && !r.id().isBlank() ? r.id() : r.slug()),
                r.name(),
                imageUrl(r.id(), r.hasImage()),
                r.ingredients() == null ? List.of() : r.ingredients(),
                r.instructions() == null ? List.of() : r.instructions(),
                r.description(),
                r.orgUrl(),
                r.tags() == null ? List.of() : r.tags(),
                false,
                r.updatedAt() != null ? r.updatedAt() : LocalDateTime.now(),
                r.slug(),
                r.onHandIngredients() == null ? List.of() : r.onHandIngredients(),
                r.servings() > 0 ? r.servings() : null);
    }

    private MealBoardResponse buildBoard(LocalDate weekStartDate, List<MealieMealPlan> entries) {
        List<MealDayResponse> days = new ArrayList<>();
        for (int dayIndex = 0; dayIndex < 7; dayIndex++) {
            LocalDate date = weekStartDate.plusDays(dayIndex);
            List<MealieMealPlan> dayEntries = entries.stream()
                    .filter(e -> date.equals(e.date()))
                    .sorted(Comparator.comparingLong(MealieMealPlan::id))
                    .toList();
            int idx = dayIndex;
            List<MealSlotResponse> slots = List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER).stream()
                    .map(mt -> toSlotResponse(weekStartDate, idx, mt, matchingEntries(dayEntries, mt)))
                    .toList();
            days.add(new MealDayResponse(date, dayIndex, slots));
        }
        return new MealBoardResponse(weekStartDate, days);
    }

    private MealSlotResponse toSlotResponse(LocalDate weekStartDate, int dayIndex, MealType mealType,
                                            List<MealieMealPlan> matches) {
        if (matches.isEmpty()) {
            return MealMapper.emptySlot(weekStartDate, dayIndex, mealType);
        }
        // Prefer non-"side" entry as primary when present
        List<MealieMealPlan> ordered = new ArrayList<>();
        matches.stream().filter(m -> !"side".equalsIgnoreCase(m.entryType())).forEach(ordered::add);
        matches.stream().filter(m -> "side".equalsIgnoreCase(m.entryType())).forEach(ordered::add);

        MealieMealPlan first = ordered.get(0);
        MealSlotEntryResponse primary = toEntryResponse(first, MealSlotRole.PRIMARY);
        List<MealSlotEntryResponse> extras = ordered.stream()
                .skip(1)
                .map(mp -> toEntryResponse(mp, MealSlotRole.EXTRA))
                .toList();
        UUID slotId = UUID.nameUUIDFromBytes(
                ("mealie-slot:" + weekStartDate.plusDays(dayIndex) + ":" + mealType).getBytes(StandardCharsets.UTF_8));
        return new MealSlotResponse(slotId, weekStartDate, dayIndex, mealType, primary, extras, first.text());
    }

    private MealSlotEntryResponse toEntryResponse(MealieMealPlan mp, MealSlotRole role) {
        UUID entryId = UUID.nameUUIDFromBytes(("mealie-mp:" + mp.id()).getBytes(StandardCharsets.UTF_8));
        boolean hasRecipe = !isBlank(mp.recipeId());
        UUID recipeId = hasRecipe ? parseUuid(mp.recipeId()) : null;
        String title = hasRecipe
                ? (!isBlank(mp.recipeName()) ? mp.recipeName() : (mp.title() != null ? mp.title() : "Planned meal"))
                : (!isBlank(mp.title()) ? mp.title() : "Planned meal");
        String image = hasRecipe ? imageUrl(mp.recipeId(), mp.recipeHasImage()) : null;
        return new MealSlotEntryResponse(
                entryId,
                role,
                hasRecipe ? MealEntrySourceType.RECIPE : MealEntrySourceType.QUICK,
                recipeId,
                title,
                image,
                mp.text(),
                mp.recipeSlug(),
                hasRecipe && mp.recipeScale() > 0 ? mp.recipeScale() : null,
                hasRecipe && mp.recipeServings() > 0 ? mp.recipeServings() : null);
    }

    private void copyEntriesToSlot(List<MealieMealPlan> srcEntries, LocalDate dstDate, MealType dstMealType,
                                   MealCollisionMode collisionMode) {
        List<MealieMealPlan> existingDst = matchingEntries(
                call(() -> client.mealPlans(dstDate, dstDate)), dstMealType);
        if (!existingDst.isEmpty() && collisionMode == null) {
            throw new ConflictException("Destination meal slot already has a planned meal.");
        }
        if (collisionMode == MealCollisionMode.REPLACE_PRIMARY) {
            for (MealieMealPlan dst : existingDst) {
                call(() -> {
                    client.deleteMealPlan(dst.id());
                    return null;
                });
            }
        }
        boolean asExtra = !existingDst.isEmpty() && collisionMode == MealCollisionMode.ADD_AS_EXTRA;
        for (int i = 0; i < srcEntries.size(); i++) {
            MealieMealPlan src = srcEntries.get(i);
            String entryType = (asExtra || i > 0) ? extraEntryType(dstMealType) : mealTypeToEntryType(dstMealType);
            double scale = src.recipeScale() > 0 ? src.recipeScale() : 1.0;
            call(() -> client.createMealPlan(dstDate, entryType, src.recipeId(), src.title(), src.text(), scale));
        }
    }

    private void createMealPlanEntry(LocalDate date, String entryType, MealEntryRequest entry, String slotNote) {
        if (entry == null) {
            return;
        }
        String recipeId = null;
        String title = "";
        String text = !isBlank(entry.note()) ? entry.note().trim() : (slotNote != null ? slotNote.trim() : "");
        double recipeScale = 1.0;
        if (entry.sourceType() == MealEntrySourceType.RECIPE && entry.recipeId() != null) {
            recipeId = entry.recipeId().toString();
            final String lookupId = recipeId;
            Optional<MealieRecipe> found = call(() -> client.recipe(lookupId));
            if (found.isPresent()) {
                recipeScale = scaleForTargetServings(found.get().servings(), DEFAULT_TARGET_SERVINGS);
            }
        } else if (!isBlank(entry.mealieSlug())) {
            String slug = normalizeSlug(entry.mealieSlug());
            Optional<MealieRecipe> found = call(() -> client.recipe(slug));
            if (found.isPresent()) {
                recipeId = found.get().id();
                recipeScale = scaleForTargetServings(found.get().servings(), DEFAULT_TARGET_SERVINGS);
            } else {
                title = entry.title() != null ? entry.title().trim() : slug;
            }
        } else {
            title = entry.title() != null ? entry.title().trim() : "";
        }
        final String finalRecipeId = recipeId;
        final String finalTitle = title;
        final String finalText = text;
        final double finalScale = recipeScale;
        call(() -> client.createMealPlan(date, entryType, finalRecipeId, finalTitle, finalText, finalScale));
    }

    static double scaleForTargetServings(double recipeServings, double targetServings) {
        if (recipeServings <= 0 || targetServings <= 0) {
            return 1.0;
        }
        return Math.round((targetServings / recipeServings) * 100.0) / 100.0;
    }

    private static List<MealieMealPlan> matchingEntries(List<MealieMealPlan> dayEntries, MealType mealType) {
        String expected = mealTypeToEntryType(mealType);
        return dayEntries.stream()
                .filter(e -> {
                    String type = e.entryType() == null ? "dinner" : e.entryType().toLowerCase(Locale.ROOT);
                    if (type.equals(expected)) {
                        return true;
                    }
                    return mealType == MealType.DINNER && "side".equals(type);
                })
                .toList();
    }

    private static String mealTypeToEntryType(MealType mealType) {
        return mealType.name().toLowerCase(Locale.ROOT);
    }

    private static String extraEntryType(MealType mealType) {
        return mealType == MealType.DINNER ? "side" : mealType.name().toLowerCase(Locale.ROOT);
    }

    private static void validateWeekStartDate(LocalDate weekStartDate) {
        if (weekStartDate == null || weekStartDate.getDayOfWeek() != DayOfWeek.SUNDAY) {
            throw new BadRequestException("weekStartDate must be a Sunday.");
        }
    }

    private ListDetailResponse toListDetail(MealieShoppingListDetail detail) {
        Map<String, ListCategoryOption> labelMap = new LinkedHashMap<>();
        int sortOrder = 0;
        for (MealieShoppingItem item : detail.items()) {
            if (!isBlank(item.labelId()) && !isBlank(item.labelName()) && !labelMap.containsKey(item.labelId())) {
                labelMap.put(item.labelId(), new ListCategoryOption(
                        parseUuid(item.labelId()), ListKind.GROCERY, item.labelName(), sortOrder++));
            }
        }
        List<ListCategoryOption> categories = List.copyOf(labelMap.values());
        ListCategoryDisplayMode mode = categories.isEmpty()
                ? ListCategoryDisplayMode.FLAT
                : ListCategoryDisplayMode.GROUPED;
        List<ListItemResponse> items = detail.items().stream().map(this::toListItem).toList();
        return new ListDetailResponse(
                parseUuid(detail.id()),
                detail.name(),
                ListKind.GROCERY,
                mode,
                null,
                categories,
                items,
                detail.createdAt() != null ? detail.createdAt() : LocalDateTime.now(),
                detail.updatedAt() != null ? detail.updatedAt() : LocalDateTime.now());
    }

    private ListItemResponse toListItem(MealieShoppingItem item) {
        UUID categoryId = !isBlank(item.labelId()) ? parseUuid(item.labelId()) : null;
        return new ListItemResponse(
                parseUuid(item.id()),
                item.text(),
                item.checked(),
                item.checked() ? item.updatedAt() : null,
                categoryId,
                item.createdAt() != null ? item.createdAt() : LocalDateTime.now(),
                item.updatedAt() != null ? item.updatedAt() : LocalDateTime.now());
    }

    private static UUID parseUuid(String raw) {
        if (isBlank(raw)) {
            return UUID.randomUUID();
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return UUID.nameUUIDFromBytes(raw.trim().getBytes(StandardCharsets.UTF_8));
        }
    }

    private boolean enabled() {
        return !isBlank(properties.getBaseUrl()) && !isBlank(properties.getWebUrl())
                && !isBlank(properties.getApiToken());
    }

    private void requireEnabled() {
        if (!enabled()) {
            throw new ServiceUnavailableException(
                    "Mealie is not set up on this server (MEALIE_BASE_URL, MEALIE_WEB_URL, MEALIE_API_TOKEN).");
        }
    }

    private <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException e) {
            log.warn("Mealie request failed: {}", e.getMessage());
            throw new ServiceUnavailableException("Mealie did not answer. Try again in a minute.", e);
        }
    }

    private String webUrl() {
        String url = properties.getWebUrl().trim();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private String recipeUrlPrefix() {
        return webUrl() + "/g/" + properties.getGroupSlug().trim() + "/r/";
    }

    private String recipeUrl(String slug) {
        return recipeUrlPrefix() + slug;
    }

    private String imageUrl(String id, boolean hasImage) {
        return hasImage && !isBlank(id)
                ? webUrl() + "/api/media/recipes/" + id + "/images/min-original.webp"
                : null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
