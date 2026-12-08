-- Phase 4 made Google Calendar the source of truth (V38). The family's own pre-Phase 4
-- events waited in calendar_event only until the backfill copied them to Google; live,
-- all 49 were copied on 2026-11-22 (checked again 2026-12-07: every NATIVE row has
-- copied_at). The inbox now points at events by Google's ids (google_calendar_id,
-- google_event_id), so its link to this table goes too.
--
-- No CASCADE: if anything else still depended on calendar_event, this should fail
-- loudly rather than drop it silently.
alter table inbox_import drop column calendar_event_id;
drop table calendar_event;
