package com.familyhub.demo.dto;

import com.familyhub.demo.model.ChoreActivityKind;
import com.familyhub.demo.model.ChoreCadence;
import com.familyhub.demo.model.ChoreCompletionStatus;
import com.familyhub.demo.model.FamilyColor;
import com.familyhub.demo.model.ListCategoryDisplayMode;
import com.familyhub.demo.model.ListKind;
import com.familyhub.demo.model.MealEntrySourceType;
import com.familyhub.demo.model.MealSlotRole;
import com.familyhub.demo.model.MealType;
import com.familyhub.demo.model.MemberRole;
import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Everything a family owns, as one file. Credentials, parents' PINs and Google tokens
 * are never part of it; nor are screensaver photos, which would make the file huge
 * (they are files in the family's photo folder, backed up with that folder, and a
 * restore leaves them be).
 * Calendar events are left out: since Phase 4 they live in Google Calendar. {@code events}
 * is kept so older files still read; a restore skips what they hold. The {@code ref}
 * fields are the ids at export time and only serve to link rows inside the document; a
 * restore assigns new ids.
 */
public record BackupDocument(
        @NotNull Integer version,
        Instant exportedAt,
        @NotNull @Valid FamilyBackup family,
        @NotNull @Valid List<MemberBackup> members,
        @NotNull @Valid List<ChoreBackup> chores,
        @NotNull @Valid ListsBackup lists,
        @NotNull @Valid List<RecipeBackup> recipes,
        @NotNull @Valid List<MealSlotBackup> meals,
        @NotNull @Valid List<EventBackup> events,
        /** Absent in backups taken before theme packs existed; treated as empty. */
        @Valid List<ThemePackBackup> themePacks,
        /** The chore log; absent in backups taken before approvals existed. */
        @Valid List<ActivityBackup> activity,
        /** Absent in backups taken before avatar packs existed; treated as empty. */
        @Valid List<AvatarPackBackup> avatarPacks,
        /** The rewards on offer; absent in backups taken before the shop existed. */
        @Valid List<RewardBackup> rewards,
        /** Teams the family follows; absent in backups taken before teams existed. Games re-sync. */
        @Valid List<FollowedTeamBackup> followedTeams,
        /** Relatives and friends kept for their birthdays; absent in backups taken before them. */
        @Valid List<BirthdayContactBackup> birthdayContacts,
        /** Family game prices and limits; absent in older backups. */
        @Valid GameSettingsBackup gameSettings,
        /** Best game scores per member; absent in older backups. */
        @Valid List<GameScoreBackup> gameScores,
        /** Saved places on the Weather screen; absent in older backups. */
        @Valid List<WeatherPlaceBackup> weatherPlaces,
        /** Learn and its flashcards; absent in backups taken before them, which restore as none. */
        @Valid LearnBackup learn
) {
    public static final int CURRENT_VERSION = 1;

    /** The shape before Learn and flashcards were backed up. */
    public BackupDocument(Integer version, Instant exportedAt, FamilyBackup family, List<MemberBackup> members,
                          List<ChoreBackup> chores, ListsBackup lists, List<RecipeBackup> recipes,
                          List<MealSlotBackup> meals, List<EventBackup> events, List<ThemePackBackup> themePacks,
                          List<ActivityBackup> activity, List<AvatarPackBackup> avatarPacks,
                          List<RewardBackup> rewards, List<FollowedTeamBackup> followedTeams,
                          List<BirthdayContactBackup> birthdayContacts, GameSettingsBackup gameSettings,
                          List<GameScoreBackup> gameScores, List<WeatherPlaceBackup> weatherPlaces) {
        this(version, exportedAt, family, members, chores, lists, recipes, meals, events, themePacks, activity,
                avatarPacks, rewards, followedTeams, birthdayContacts, gameSettings, gameScores, weatherPlaces, null);
    }

    /** The shape before game settings, game scores and saved weather places were backed up. */
    public BackupDocument(Integer version, Instant exportedAt, FamilyBackup family, List<MemberBackup> members,
                          List<ChoreBackup> chores, ListsBackup lists, List<RecipeBackup> recipes,
                          List<MealSlotBackup> meals, List<EventBackup> events, List<ThemePackBackup> themePacks,
                          List<ActivityBackup> activity, List<AvatarPackBackup> avatarPacks,
                          List<RewardBackup> rewards, List<FollowedTeamBackup> followedTeams,
                          List<BirthdayContactBackup> birthdayContacts) {
        this(version, exportedAt, family, members, chores, lists, recipes, meals, events, themePacks, activity,
                avatarPacks, rewards, followedTeams, birthdayContacts, null, null, (List<WeatherPlaceBackup>) null);
    }

    /** The shape before the chore log existed. */
    public BackupDocument(Integer version, Instant exportedAt, FamilyBackup family, List<MemberBackup> members,
                          List<ChoreBackup> chores, ListsBackup lists, List<RecipeBackup> recipes,
                          List<MealSlotBackup> meals, List<EventBackup> events, List<ThemePackBackup> themePacks) {
        this(version, exportedAt, family, members, chores, lists, recipes, meals, events, themePacks, null);
    }

    /** The shape before avatar packs existed. */
    public BackupDocument(Integer version, Instant exportedAt, FamilyBackup family, List<MemberBackup> members,
                          List<ChoreBackup> chores, ListsBackup lists, List<RecipeBackup> recipes,
                          List<MealSlotBackup> meals, List<EventBackup> events, List<ThemePackBackup> themePacks,
                          List<ActivityBackup> activity) {
        this(version, exportedAt, family, members, chores, lists, recipes, meals, events, themePacks, activity, null);
    }

    /** The shape before the rewards shop existed. */
    public BackupDocument(Integer version, Instant exportedAt, FamilyBackup family, List<MemberBackup> members,
                          List<ChoreBackup> chores, ListsBackup lists, List<RecipeBackup> recipes,
                          List<MealSlotBackup> meals, List<EventBackup> events, List<ThemePackBackup> themePacks,
                          List<ActivityBackup> activity, List<AvatarPackBackup> avatarPacks) {
        this(version, exportedAt, family, members, chores, lists, recipes, meals, events, themePacks, activity,
                avatarPacks, null);
    }

    /** The shape before followed teams existed. */
    public BackupDocument(Integer version, Instant exportedAt, FamilyBackup family, List<MemberBackup> members,
                          List<ChoreBackup> chores, ListsBackup lists, List<RecipeBackup> recipes,
                          List<MealSlotBackup> meals, List<EventBackup> events, List<ThemePackBackup> themePacks,
                          List<ActivityBackup> activity, List<AvatarPackBackup> avatarPacks,
                          List<RewardBackup> rewards) {
        this(version, exportedAt, family, members, chores, lists, recipes, meals, events, themePacks, activity,
                avatarPacks, rewards, null);
    }

    /** The shape before birthday contacts existed. */
    public BackupDocument(Integer version, Instant exportedAt, FamilyBackup family, List<MemberBackup> members,
                          List<ChoreBackup> chores, ListsBackup lists, List<RecipeBackup> recipes,
                          List<MealSlotBackup> meals, List<EventBackup> events, List<ThemePackBackup> themePacks,
                          List<ActivityBackup> activity, List<AvatarPackBackup> avatarPacks,
                          List<RewardBackup> rewards, List<FollowedTeamBackup> followedTeams) {
        this(version, exportedAt, family, members, chores, lists, recipes, meals, events, themePacks, activity,
                avatarPacks, rewards, followedTeams, null);
    }

    /** A relative or friend kept for their birthday; checked again on restore. */
    public record BirthdayContactBackup(
            @NotBlank String name,
            @NotNull MemberBirthday birthday,
            String avatarUrl
    ) {}

    /** Game prices and kid limits. */
    public record GameSettingsBackup(
            boolean enabled,
            int pointsPerBlock,
            int blockMinutes,
            boolean allowedHoursEnabled,
            LocalTime allowedFrom,
            LocalTime allowedUntil,
            boolean dailyCapEnabled,
            Integer dailyCapMinutes,
            boolean choresFirst,
            boolean pinToStart,
            int maxPointsPerSession,
            /** Missing from backups made before 2026-12-14: restored as on, the default. */
            Boolean addTimeEnabled
    ) {}

    /** One member's best score in one game. */
    public record GameScoreBackup(
            @NotBlank String member,
            @NotBlank String game,
            int score,
            @NotNull Instant achievedAt
    ) {}

    /** One tracked place on the Weather screen. */
    public record WeatherPlaceBackup(
            @NotBlank String name,
            double latitude,
            double longitude
    ) {}

    /** A team the family follows; {@code fans} are member refs in this file. */
    public record FollowedTeamBackup(
            @NotNull com.familyhub.demo.sports.SportsLeague league,
            @NotBlank String providerTeamId,
            @NotBlank String name,
            String shortName,
            String abbreviation,
            String logoUrl,
            String color,
            boolean showOnCalendar,
            boolean hideScores,
            List<String> fans
    ) {}

    /**
     * One line of the chore log. Refs point at members and chores in this file, or are
     * null when the member or chore had been deleted; the names keep the line readable.
     */
    public record ActivityBackup(
            String chore,
            @NotBlank String choreTitle,
            String member,
            @NotBlank String memberName,
            @NotNull ChoreActivityKind kind,
            int points,
            String actor,
            String actorName,
            String reason,
            LocalDate periodStartDate,
            @NotNull Instant occurredAt
    ) {}

    /** A look the family imported, as the exact document; validated again on restore. */
    public record ThemePackBackup(
            @NotBlank String name,
            boolean dark,
            @NotBlank String document
    ) {}

    /** A set of characters the family imported, as the exact document; validated again on restore. */
    public record AvatarPackBackup(
            @NotBlank String name,
            @NotBlank String document
    ) {}

    public record FamilyBackup(
            @NotBlank String name,
            String timezone,
            String weatherLocation,
            Double latitude,
            Double longitude,
            /** Absent in backups taken before members had their own look: the family keeps its own. */
            Integer themeRevertMinutes
    ) {
        /** The shape before members had their own look. */
        public FamilyBackup(String name, String timezone, String weatherLocation, Double latitude, Double longitude) {
            this(name, timezone, weatherLocation, latitude, longitude, null);
        }
    }

    public record MemberBackup(
            @NotBlank String ref,
            @NotBlank String name,
            @NotNull FamilyColor color,
            String avatarUrl,
            String email,
            /** Absent in backups taken before birthdays existed. */
            MemberBirthday birthday,
            /** Absent in backups taken before roles existed: existing members keep theirs. */
            MemberRole role,
            /** {@code builtin:<id>} or {@code pack:<name>}; absent before members had their own look. */
            String theme,
            /** Their look after sunset; absent before members had a night look. */
            String nightTheme,
            /** Absent before hats; a hat the app no longer draws is dropped on restore. */
            String hat
    ) {
        /** The shape before hats. */
        public MemberBackup(String ref, String name, FamilyColor color, String avatarUrl, String email,
                            MemberBirthday birthday, MemberRole role, String theme, String nightTheme) {
            this(ref, name, color, avatarUrl, email, birthday, role, theme, nightTheme, null);
        }

        /** The shape before members had a night look. */
        public MemberBackup(String ref, String name, FamilyColor color, String avatarUrl, String email,
                            MemberBirthday birthday, MemberRole role, String theme) {
            this(ref, name, color, avatarUrl, email, birthday, role, theme, null, null);
        }

        /** The shape before members had their own look. */
        public MemberBackup(String ref, String name, FamilyColor color, String avatarUrl, String email,
                            MemberBirthday birthday, MemberRole role) {
            this(ref, name, color, avatarUrl, email, birthday, role, null);
        }

        /** The shape before roles existed. */
        public MemberBackup(String ref, String name, FamilyColor color, String avatarUrl, String email,
                            MemberBirthday birthday) {
            this(ref, name, color, avatarUrl, email, birthday, (MemberRole) null);
        }
    }

    public record ChoreBackup(
            @NotBlank String ref,
            @NotBlank String title,
            @NotNull ChoreCadence cadence,
            List<DayOfWeek> daysOfWeek,
            /** Member ref, or null for a chore anyone can do. */
            String assignedTo,
            @NotNull LocalDate activeFrom,
            LocalDateTime archivedAt,
            @NotNull @Valid List<CompletionBackup> completions,
            /** Absent in backups taken before points existed. */
            Integer points,
            /** AFTER_DONE and EVERY_N_DAYS only; absent in backups taken before it existed. */
            Integer repeatEveryDays,
            /** Absent in backups taken before times of day existed. */
            @JsonFormat(pattern = "HH:mm") LocalTime timeOfDay,
            /** Absent in backups taken before chore icons existed. */
            String icon
    ) {
        /** The shape before repeat-after-done, times of day and icons. */
        public ChoreBackup(String ref, String title, ChoreCadence cadence, List<DayOfWeek> daysOfWeek,
                           String assignedTo, LocalDate activeFrom, LocalDateTime archivedAt,
                           List<CompletionBackup> completions, Integer points) {
            this(ref, title, cadence, daysOfWeek, assignedTo, activeFrom, archivedAt, completions, points,
                    null, null, null);
        }

        /** The shape before points existed. */
        public ChoreBackup(String ref, String title, ChoreCadence cadence, List<DayOfWeek> daysOfWeek,
                           String assignedTo, LocalDate activeFrom, LocalDateTime archivedAt,
                           List<CompletionBackup> completions) {
            this(ref, title, cadence, daysOfWeek, assignedTo, activeFrom, archivedAt, completions, null);
        }
    }

    public record CompletionBackup(
            @NotNull LocalDate periodStartDate,
            @NotNull LocalDate periodEndDate,
            @NotNull LocalDateTime completedAt,
            String completedBy,
            /** Absent in backups taken before approvals existed: treated as approved. */
            ChoreCompletionStatus status,
            Integer pointsAwarded
    ) {
        /** The shape before approvals existed. */
        public CompletionBackup(LocalDate periodStartDate, LocalDate periodEndDate, LocalDateTime completedAt,
                                String completedBy) {
            this(periodStartDate, periodEndDate, completedAt, completedBy, null, null);
        }
    }

    public record ListsBackup(
            Boolean showCompletedByDefault,
            @NotNull @Valid List<CategoryBackup> categories,
            @NotNull @Valid List<ListBackup> lists
    ) {}

    public record CategoryBackup(
            @NotBlank String ref,
            @NotNull ListKind kind,
            @NotBlank String name,
            int sortOrder
    ) {}

    public record ListBackup(
            @NotBlank String name,
            @NotNull ListKind kind,
            @NotNull ListCategoryDisplayMode categoryDisplayMode,
            Boolean showCompletedOverride,
            @NotNull @Valid List<ItemBackup> items
    ) {}

    public record ItemBackup(
            @NotBlank String text,
            boolean completed,
            LocalDateTime completedAt,
            /** Category ref, or null. */
            String category
    ) {}

    public record RecipeBackup(
            @NotBlank String ref,
            @NotBlank String title,
            String imageUrl,
            String note,
            String sourceUrl,
            boolean favorite,
            @NotNull List<String> ingredients,
            @NotNull List<String> instructions,
            @NotNull List<String> tags
    ) {}

    public record MealSlotBackup(
            @NotNull LocalDate weekStartDate,
            int dayIndex,
            @NotNull MealType mealType,
            String note,
            @NotNull @Valid List<MealEntryBackup> entries
    ) {}

    public record MealEntryBackup(
            @NotNull MealSlotRole role,
            @NotNull MealEntrySourceType sourceType,
            /** Recipe ref, or null. */
            String recipe,
            @NotBlank String titleSnapshot,
            String imageUrlSnapshot,
            String noteSnapshot,
            /** Mealie recipe slug, or null (absent in files made before V53). */
            String mealieSlug
    ) {
        /** An entry with no Mealie link. */
        public MealEntryBackup(MealSlotRole role, MealEntrySourceType sourceType, String recipe,
                               String titleSnapshot, String imageUrlSnapshot, String noteSnapshot) {
            this(role, sourceType, recipe, titleSnapshot, imageUrlSnapshot, noteSnapshot, null);
        }
    }

    public record EventBackup(
            @NotBlank String ref,
            @NotBlank String title,
            @NotNull LocalDate date,
            LocalDate endDate,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            boolean allDay,
            @NotBlank String member,
            String location,
            String description,
            String recurrenceRule,
            /** Ref of the recurring parent when this row is an exception. */
            String recurringEvent,
            LocalDate originalDate,
            boolean cancelled,
            String exdates
    ) {}
}
