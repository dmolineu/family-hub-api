package com.familyhub.demo.integration;

import com.familyhub.demo.config.TestcontainersConfig;
import com.familyhub.demo.inbox.MailReader;
import com.familyhub.demo.inbox.MailReaderException;
import com.familyhub.demo.inbox.MailReading;
import com.familyhub.demo.inbox.ReadingRequest;
import com.familyhub.demo.inbox.ReplyReading;
import com.familyhub.demo.inbox.ReplyRequest;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.InboxSender;
import com.familyhub.demo.repository.FamilyRepository;
import com.familyhub.demo.repository.InboxMessageRepository;
import com.familyhub.demo.repository.InboxSenderRepository;
import com.familyhub.demo.scheduler.InboxPoller;
import com.familyhub.demo.service.HeicDecoder;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.user.GreenMailUser;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.jayway.jsonpath.JsonPath;
import jakarta.activation.DataHandler;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The family inbox, against a real IMAP server: who may send, what an emailed photo
 * becomes, and where each message is filed afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FamilyInboxIntegrationTest.SwitchableHeicDecoder.class,
        FamilyInboxIntegrationTest.ScriptedReader.class, com.familyhub.demo.config.FakeGoogleTestConfig.class})
@ActiveProfiles("test")
class FamilyInboxIntegrationTest {

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP_IMAP);

    private static final String FAMILY = "inbox_family";
    private static final String PASSWORD = "TestPassword123!";
    private static final String DAD = "dad@example.com";
    private static final String MOM = "mom@example.com";
    private static final String KID = "kid@example.com";
    private static final String GMAIL_VERIFIED = "mx.google.com; dkim=pass header.i=@example.com;"
            + " dmarc=pass header.from=example.com";

    @DynamicPropertySource
    static void inbox(DynamicPropertyRegistry registry) {
        registry.add("inbox.imap-host", () -> "localhost");
        registry.add("inbox.imap-port", () -> ServerSetupTest.IMAP.getPort());
        registry.add("inbox.imap-ssl", () -> "false");
        registry.add("inbox.username", () -> "hub");
        registry.add("inbox.address", () -> "hub@localhost");
        registry.add("inbox.smtp-host", () -> "localhost");
        registry.add("inbox.smtp-port", () -> ServerSetupTest.SMTP.getPort());
        registry.add("inbox.smtp-ssl", () -> "false");
        registry.add("inbox.password", () -> "secret");
        registry.add("inbox.family-username", () -> FAMILY);
        // Readings happen when a test asks, never on their own.
        registry.add("inbox.initial-delay", () -> "PT1H");
        registry.add("inbox.poll-interval", () -> "PT1H");
    }

    /** Stands in for heif-dec: switched on, any HEIC "decodes" to a JPEG. */
    @TestConfiguration
    static class SwitchableHeicDecoder {
        static final AtomicBoolean AVAILABLE = new AtomicBoolean(false);

        @Bean
        @Primary
        HeicDecoder switchableHeicDecoder() {
            return new HeicDecoder() {
                @Override
                public boolean available() {
                    return AVAILABLE.get();
                }

                @Override
                public byte[] toJpeg(Path heic) throws IOException {
                    try {
                        return jpeg(4032, 3024);
                    } catch (Exception e) {
                        throw new IOException(e);
                    }
                }
            };
        }
    }

    /** Stands in for Claude: answers with whatever the test scripted, and counts its calls. */
    @TestConfiguration
    static class ScriptedReader {
        static final AtomicBoolean AVAILABLE = new AtomicBoolean(true);
        static final AtomicReference<MailReading> NEXT = new AtomicReference<>();
        static final AtomicReference<MailReaderException> FAIL_ONCE = new AtomicReference<>();
        static final AtomicInteger CALLS = new AtomicInteger();
        static final AtomicReference<String> PROBLEM = new AtomicReference<>();
        static final AtomicReference<ReplyReading> NEXT_REPLY = new AtomicReference<>();
        static final AtomicReference<ReplyRequest> LAST_REPLY = new AtomicReference<>();

        @Bean
        @Primary
        MailReader scriptedMailReader() {
            return new MailReader() {
                @Override
                public boolean available() {
                    return AVAILABLE.get();
                }

                @Override
                public Optional<String> problem() {
                    return Optional.ofNullable(PROBLEM.get());
                }

                @Override
                public MailReading read(ReadingRequest request) throws MailReaderException {
                    CALLS.incrementAndGet();
                    MailReaderException failure = FAIL_ONCE.getAndSet(null);
                    if (failure != null) {
                        throw failure;
                    }
                    return NEXT.get();
                }

                @Override
                public ReplyReading readReply(ReplyRequest request) {
                    CALLS.incrementAndGet();
                    LAST_REPLY.set(request);
                    return NEXT_REPLY.get();
                }
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private InboxPoller poller;

    @Autowired
    private FamilyRepository familyRepository;

    @Autowired
    private InboxSenderRepository senderRepository;

    @Autowired
    private InboxMessageRepository messageRepository;

    // Phase 4: inbox events go to Google; the family is connected to the fake one.
    @Autowired
    private com.familyhub.demo.config.FakeGoogleTestConfig.FakeGoogleFamilies googleFamilies;

    @Autowired
    private com.familyhub.demo.service.CalendarQueryService calendarQuery;

    private GreenMailUser hub;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        hub = greenMail.setUser("hub@localhost", "hub", "secret");
        token = signIn();
        googleFamilies.connect(familyRepository.findByUsername(FAMILY).orElseThrow().getId());
    }

    @AfterEach
    void reset() {
        google.stopFailing();
        SwitchableHeicDecoder.AVAILABLE.set(false);
        ScriptedReader.AVAILABLE.set(true);
        ScriptedReader.NEXT.set(null);
        ScriptedReader.FAIL_ONCE.set(null);
        ScriptedReader.PROBLEM.set(null);
        ScriptedReader.NEXT_REPLY.set(null);
        ScriptedReader.LAST_REPLY.set(null);
        ScriptedReader.CALLS.set(0);
    }

    @Test
    void aParentsEmailedPhotoJoinsTheLibraryAndTheMessageIsFiled() throws Exception {
        int before = photoCount();
        // iPhone Mail signs every message; a signature alone is not a message to read.
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<beach-1@example.com>", "Beach day",
                "Sent from my iPhone", jpegPart("IMG_0001.JPG", jpeg(3000, 2000))));

        poller.pollNow();

        assertThat(photoCount()).isEqualTo(before + 1);
        assertThat(count("INBOX")).isZero();
        assertThat(count("FamilyHub-Processed")).isEqualTo(1);

        // The same message delivered again (a resend, a second copy) is not imported twice.
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<beach-1@example.com>", "Beach day", "",
                jpegPart("IMG_0001.JPG", jpeg(3000, 2000))));
        poller.pollNow();
        assertThat(photoCount()).isEqualTo(before + 1);
        // ...and it is filed like the first, not left to be tried again every reading.
        assertThat(count("INBOX")).isZero();
        assertThat(count("FamilyHub-Processed")).isEqualTo(2);
    }

    @Test
    void anIphoneHeicPhotoIsConvertedWhenTheServerCanDecodeIt() throws Exception {
        SwitchableHeicDecoder.AVAILABLE.set(true);
        int before = photoCount();
        MimeBodyPart heic = new MimeBodyPart();
        heic.setDataHandler(new DataHandler(new ByteArrayDataSource(new byte[] {0, 0, 0, 24, 'f', 't', 'y', 'p'},
                "image/heic")));
        heic.setFileName("IMG_0002.HEIC");
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<heic-1@example.com>", "", "", heic));

        poller.pollNow();

        assertThat(photoCount()).isEqualTo(before + 1);
        assertThat(count("FamilyHub-Processed")).isEqualTo(1);
    }

    @Test
    void photosSentWithAVideoGmailPutOnDriveAreAddedWithoutTheVideo() throws Exception {
        int before = photoCount();
        // What Gmail's app writes for a video too large to attach (a real message, 2026-12-16).
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<drive-video-1@example.com>", "", """
                <https://drive.google.com/file/d/1-abc_DEF/view?usp=drivesdk>
                20261211_215339.mp4
                <https://drive.google.com/file/d/1-abc_DEF/view?usp=drivesdk>
                """, jpegPart("a.jpg", jpeg(1200, 900)), jpegPart("b.jpg", jpeg(1200, 900))));

        poller.pollNow();

        assertThat(photoCount()).isEqualTo(before + 2);
        assertThat(ScriptedReader.CALLS.get()).isZero();
        assertThat(count("FamilyHub-Processed")).isEqualTo(1);
        assertThat(detailOf("<drive-video-1@example.com>")).contains("2 photo(s) added", "videos are not taken");
    }

    @Test
    void theSenderOfPhotosIsToldHowManyWereAdded() throws Exception {
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<photo-reply-1@example.com>", "#photos", "",
                jpegPart("a.jpg", jpeg(1200, 900)), jpegPart("b.jpg", jpeg(1200, 900))));

        poller.pollNow();

        MimeMessage reply = latestReplyTo(DAD);
        assertThat(reply.getSubject()).isEqualTo("Re: #photos");
        assertThat(reply.getHeader("In-Reply-To")[0]).isEqualTo("<photo-reply-1@example.com>");
        assertThat(text(reply)).contains("2 photos added");
    }

    @Test
    void photosSentWithAnAttachedVideoAreAddedWithoutTheVideo() throws Exception {
        int before = photoCount();
        MimeBodyPart video = new MimeBodyPart();
        video.setDataHandler(new DataHandler(new ByteArrayDataSource(new byte[] {1, 2, 3}, "video/mp4")));
        video.setFileName("clip.mp4");
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<video-1@example.com>", "", "",
                jpegPart("a.jpg", jpeg(1200, 900)), video));

        poller.pollNow();

        assertThat(photoCount()).isEqualTo(before + 1);
        assertThat(ScriptedReader.CALLS.get()).isZero();
        assertThat(detailOf("<video-1@example.com>")).contains("1 photo(s) added", "videos are not taken");
    }

    @Test
    void aDriveLinkStillGoesToTheReaderWithWordsOrWhenItIsNotAVideoOrPicture() throws Exception {
        String link = "<https://drive.google.com/file/d/1-abc_DEF/view?usp=drivesdk>\n";
        int number = 0;
        for (String text : List.of(link + "clip.mp4\nThe recital is Friday at 6", link + "Recital Friday at 6, clip.mp4",
                link + "flyer.pdf", link)) {
            ScriptedReader.NEXT.set(events());
            int before = photoCount();
            int readerCalls = ScriptedReader.CALLS.get();
            hub.deliver(mail(DAD, GMAIL_VERIFIED, "<drive-words-" + number++ + "@example.com>", "", text,
                    jpegPart("a.jpg", jpeg(1200, 900))));

            poller.pollNow();

            assertThat(ScriptedReader.CALLS.get()).as(text).isEqualTo(readerCalls + 1);
            assertThat(photoCount()).as(text).isEqualTo(before);
        }
    }

    @Test
    void aStrangersMessageIsLabelledUnrecognisedAndNotRead() throws Exception {
        int before = photoCount();
        hub.deliver(mail("stranger@example.net", "mx.google.com; dmarc=pass header.from=example.net",
                "<spam-1@example.net>", "Free photos", "", jpegPart("x.jpg", jpeg(800, 600))));

        poller.pollNow();

        assertThat(photoCount()).isEqualTo(before);
        assertThat(count("FamilyHub-Unrecognised")).isEqualTo(1);
    }

    @Test
    void aFamilyAddressWithoutGmailsVerificationIsTreatedAsAStranger() throws Exception {
        int before = photoCount();
        hub.deliver(mail(DAD, null, "<forged-1@example.com>", "Photo", "",
                jpegPart("x.jpg", jpeg(800, 600))));

        poller.pollNow();

        assertThat(photoCount()).isEqualTo(before);
        assertThat(count("FamilyHub-Unrecognised")).isEqualTo(1);
    }

    @Test
    void anAddressTheFamilyAddedMaySendToo() throws Exception {
        Family family = familyRepository.findByUsername(FAMILY).orElseThrow();
        if (senderRepository.findByFamilyAndAddress(family, "grandma@example.org").isEmpty()) {
            InboxSender grandma = new InboxSender();
            grandma.setFamily(family);
            grandma.setAddress("grandma@example.org");
            grandma.setCreatedAt(Instant.now());
            senderRepository.save(grandma);
        }
        int before = photoCount();
        hub.deliver(mail("Grandma@Example.org", "mx.google.com; dmarc=pass header.from=example.org",
                "<grandma-1@example.org>", "The kids", "", jpegPart("kids.jpg", jpeg(1200, 900))));

        poller.pollNow();

        assertThat(photoCount()).isEqualTo(before + 1);
        assertThat(messageRepository.findByFamilyAndMessageId(family, "<grandma-1@example.org>")).isPresent();
    }

    @Test
    void aFlyersClearDatesGoOnTheCalendarAndTheSenderAndBothParentsAreTold() throws Exception {
        ScriptedReader.NEXT.set(events(
                timed("Soccer practice", "2027-03-06", "9:00 AM", "10:30 AM", MailReading.Confidence.HIGH, "Mom"),
                allDay("Picture day", "2027-03-11", MailReading.Confidence.LOW, "The flyer gives no year")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<flyer-2@example.com>", "Spring schedule", "See the attached flyer",
                pdfPart()));

        poller.pollNow();

        assertThat(eventTitles("2027-03-01", "2027-03-31")).contains("Soccer practice").doesNotContain("Picture day");
        // Phase 4: it went to Google, and the inbox record points at Google's copy.
        assertThat(googleTitles()).contains("Soccer practice");
        assertThat(eventMember("2027-03-01", "2027-03-31", "Soccer practice")).isEqualTo(memberId("Mom"));
        assertThat(count("FamilyHub-Processed")).isEqualTo(1);

        MimeMessage reply = latestReplyTo(DAD);
        assertThat(reply.getHeader("In-Reply-To", null)).isEqualTo("<flyer-2@example.com>");
        assertThat(reply.getRecipients(Message.RecipientType.CC)).extracting(Object::toString).contains(MOM);
        String body = GreenMailUtil.getBody(reply);
        assertThat(body).contains("Soccer practice").contains("Picture day").contains("UNDO");
        // One numbering for everything the flyer held, so a reply can name an added event as well.
        assertThat(text(reply)).contains("  1. Soccer practice").contains("  2. Picture day");
    }

    @Test
    void whenGoogleCannotBeReachedASureEventWaitsForAParentInsteadOfBeingLost() throws Exception {
        ScriptedReader.NEXT.set(events(
                timed("Robotics club", "2027-05-04", "3:00 PM", "4:00 PM", MailReading.Confidence.HIGH, "Kid")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<robotics-1@example.com>", "Robotics club", "Tuesdays", pdfPart()));
        google.failAllWith(com.familyhub.demo.google.GoogleCalendarException.Kind.UNAVAILABLE);
        try {
            poller.pollNow();
        } finally {
            google.stopFailing();
        }

        assertThat(googleTitles()).doesNotContain("Robotics club");
        assertThat(text(latestReplyTo(DAD))).contains("Waiting for a parent to check").contains("Robotics club");
        mockMvc.perform(get("/api/inbox").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.imports[?(@.title == 'Robotics club')].status").value(
                        org.hamcrest.Matchers.contains("PENDING")));
    }

    @Test
    void sureEventsGoOnWithoutApprovalAndAParentsReplyCorrectsThem() throws Exception {
        // A weekly class whose email also links a sign-up form: its dates are plain, so all go on.
        ScriptedReader.NEXT.set(events(
                timed("Flag football", "2027-11-08", "2:15 PM", "3:25 PM", MailReading.Confidence.HIGH, "Kid"),
                timed("Flag football", "2027-11-15", "2:15 PM", "3:25 PM", MailReading.Confidence.HIGH, "Kid"),
                timed("Flag football", "2027-11-22", "2:15 PM", "3:25 PM", MailReading.Confidence.HIGH, "Kid")));
        hub.deliver(mail(MOM, GMAIL_VERIFIED, "<football-1@example.com>", "Fwd: flag football",
                "Mondays after school. Register here.", pdfPart()));
        poller.pollNow();

        assertThat(eventDates("2027-11-01", "2027-11-30", "Flag football"))
                .containsExactlyInAnyOrder("2027-11-08", "2027-11-15", "2027-11-22");
        MimeMessage confirmation = latestReplyTo(MOM);
        // Numbered so a reply can say which; nothing waits for APPROVED, and it says how to correct them.
        assertThat(text(confirmation)).contains("Added to the calendar").contains("  1. Flag football")
                .contains("  3. Flag football").doesNotContain("APPROVED").doesNotContain("Waiting")
                .contains("what to change").contains("UNDO");
        ScriptedReader.NEXT_REPLY.set(new ReplyReading(List.of(
                // The reader repeating an event as it is changes nothing.
                new ReplyReading.Decision(1, ReplyReading.Action.ADD,
                        timed("Flag football", "2027-11-08", "2:15 PM", "3:25 PM", MailReading.Confidence.HIGH, "Kid")),
                new ReplyReading.Decision(2, ReplyReading.Action.ADD,
                        timed("Flag football", "2027-11-15", "3:00 PM", "4:10 PM", MailReading.Confidence.HIGH, "Kid")),
                new ReplyReading.Decision(3, ReplyReading.Action.TURN_DOWN, null)), ""));

        // Dad was copied on the confirmation Mom's forward got; a parent's reply corrects it.
        hub.deliver(replyingTo(confirmation.getMessageID(), DAD, GMAIL_VERIFIED, "<football-fix@example.com>",
                "Re: Fwd: flag football", "The 15th starts at 3, and there's none on the 22nd\n\n"
                        + "On Fri, Nov 6, 2026 at 9:36 PM Family Hub <hub@localhost> wrote:\n> 1. Flag football"));
        poller.pollNow();

        // The reader sees the events as they are on the calendar, by the numbers the email showed.
        ReplyRequest asked = ScriptedReader.LAST_REPLY.get();
        assertThat(asked.text()).isEqualTo("The 15th starts at 3, and there's none on the 22nd");
        assertThat(asked.events()).extracting(ReplyRequest.Listed::number).containsExactly(1, 2, 3);
        assertThat(asked.events()).allSatisfy(listed -> {
            assertThat(listed.onCalendar()).isTrue();
            assertThat(listed.event().startTime()).isEqualTo("2:15 PM");
            assertThat(listed.event().people()).containsExactly("Kid");
        });
        assertThat(eventDates("2027-11-01", "2027-11-30", "Flag football"))
                .containsExactlyInAnyOrder("2027-11-08", "2027-11-15");
        assertThat(eventStart("2027-11-08", "2027-11-08", "Flag football")).isEqualTo("2:15 PM");
        assertThat(eventStart("2027-11-15", "2027-11-15", "Flag football")).isEqualTo("3:00 PM");
        assertThat(eventMember("2027-11-15", "2027-11-15", "Flag football")).isEqualTo(memberId("Kid"));
        String done = text(latestReplyTo(DAD));
        assertThat(done).contains("Changed").contains("  2. Flag football").contains("3:00 PM")
                .contains("Taken off").contains("  3. Flag football").doesNotContain("  1. Flag football");
    }

    @Test
    void aSureEventWithAnOpenQuestionStillGoesOnAndTheReplyAsksIt() throws Exception {
        ScriptedReader.NEXT.set(events(new MailReading.ReadEvent("Art club", "2027-11-23", "", false, "3:30 PM",
                "4:30 PM", "", List.of(), MailReading.Confidence.HIGH,
                "The email does not say whether there is a class in Thanksgiving week.")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<art-1@example.com>", "Art club", "Tuesdays all fall", pdfPart()));

        poller.pollNow();

        assertThat(eventTitles("2027-11-01", "2027-11-30")).contains("Art club");
        assertThat(text(latestReplyTo(DAD))).contains("  1. Art club")
                .contains("Worth checking: The email does not say whether there is a class in Thanksgiving week.")
                .doesNotContain("Waiting");
    }

    @Test
    void onlyAParentCanCorrectAddedEventsByEmail() throws Exception {
        ScriptedReader.NEXT.set(events(
                timed("Chess club", "2027-10-12", "3:00 PM", "4:00 PM", MailReading.Confidence.HIGH, "Kid")));
        hub.deliver(mail(KID, GMAIL_VERIFIED, "<chess-1@example.com>", "Chess club", "Tuesday", pdfPart()));
        poller.pollNow();
        MimeMessage confirmation = latestReplyTo(KID);
        int readerCalls = ScriptedReader.CALLS.get();

        hub.deliver(replyingTo(confirmation.getMessageID(), KID, GMAIL_VERIFIED, "<chess-kid@example.com>",
                "Re: Chess club", "It starts at 4"));
        poller.pollNow();

        assertThat(ScriptedReader.CALLS.get()).isEqualTo(readerCalls);
        assertThat(eventStart("2027-10-01", "2027-10-31", "Chess club")).isEqualTo("3:00 PM");
        assertThat(text(latestReplyTo(KID))).containsIgnoringCase("only a parent");
    }

    @Test
    void replyingUndoTakesTheAddedEventsOffTheCalendar() throws Exception {
        ScriptedReader.NEXT.set(events(
                timed("Swim meet", "2027-04-10", "8:00 AM", "12:00 PM", MailReading.Confidence.HIGH, "")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<flyer-3@example.com>", "Swim meet", "Saturday!", pdfPart()));
        poller.pollNow();
        assertThat(eventTitles("2027-04-01", "2027-04-30")).contains("Swim meet");
        String confirmation = latestReplyTo(DAD).getMessageID();
        int readerCalls = ScriptedReader.CALLS.get();

        hub.deliver(replyingTo(confirmation, DAD, GMAIL_VERIFIED, "<undo-1@example.com>", "Re: Swim meet",
                "Undo\n\nOn Tue, the Family Hub wrote:\n> Added to the calendar: Swim meet"));
        poller.pollNow();

        assertThat(eventTitles("2027-04-01", "2027-04-30")).doesNotContain("Swim meet");
        assertThat(googleTitles()).doesNotContain("Swim meet");
        // The undo is understood without reading the message again.
        assertThat(ScriptedReader.CALLS.get()).isEqualTo(readerCalls);
        assertThat(GreenMailUtil.getBody(latestReplyTo(DAD))).contains("Taken off").contains("Swim meet");
    }

    @Test
    void aScreenshotWhoseSubjectSaysEventIsReadForEventsNotKeptAsAPhoto() throws Exception {
        for (String subject : List.of("Add event", "#event")) {
            String title = "Open house " + subject.length();
            ScriptedReader.NEXT.set(events(
                    timed(title, "2027-06-05", "10:00 AM", "11:00 AM", MailReading.Confidence.HIGH, "")));
            int before = photoCount();
            int readerCalls = ScriptedReader.CALLS.get();
            // A phone's share sheet: one screenshot, the subject, and no words in the body.
            hub.deliver(mail(DAD, GMAIL_VERIFIED, "<openhouse-" + subject.length() + "@example.com>", subject, "",
                    jpegPart("Screenshot_20270601.jpg", jpeg(1080, 2400))));

            poller.pollNow();

            assertThat(ScriptedReader.CALLS.get()).as(subject).isEqualTo(readerCalls + 1);
            assertThat(photoCount()).as(subject).isEqualTo(before);
            assertThat(eventTitles("2027-06-01", "2027-06-30")).as(subject).contains(title);
        }
    }

    @Test
    void aParentRepliesApprovedAndTheWaitingEventsGoOnTheCalendar() throws Exception {
        ScriptedReader.NEXT.set(events(
                allDay("Parade of Lights", "2027-12-13", MailReading.Confidence.MEDIUM, "No start time"),
                allDay("Parade of Lights", "2027-12-20", MailReading.Confidence.MEDIUM, "No start time")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<parade-1@example.com>", "#event", "", pdfPart()));
        poller.pollNow();
        assertThat(eventTitles("2027-12-01", "2027-12-31")).doesNotContain("Parade of Lights");
        MimeMessage confirmation = latestReplyTo(DAD);
        // The confirmation numbers what waits and says how to decide by replying.
        assertThat(GreenMailUtil.getBody(confirmation)).contains("1. Parade of Lights").contains("2. Parade of Lights")
                .contains("APPROVED");
        // Approving needs no reader: the word alone is enough, even while the reader is away.
        ScriptedReader.AVAILABLE.set(false);
        int readerCalls = ScriptedReader.CALLS.get();

        // Mom was copied on the confirmation; her reply decides as well as Dad's would.
        hub.deliver(replyingTo(confirmation.getMessageID(), MOM, GMAIL_VERIFIED, "<parade-ok@example.com>",
                "Re: #event", "Approved!\n\nOn Sun, Nov 1, 2026 at 9:24 AM Family Hub <\nhub@localhost> wrote:\n"
                        + "> 1. Parade of Lights"));
        poller.pollNow();

        assertThat(eventDates("2027-12-01", "2027-12-31", "Parade of Lights"))
                .containsExactlyInAnyOrder("2027-12-13", "2027-12-20");
        assertThat(ScriptedReader.CALLS.get()).isEqualTo(readerCalls);
        assertThat(count("FamilyHub-Processed")).isEqualTo(2);
        MimeMessage done = latestReplyTo(MOM);
        assertThat(done.getHeader("In-Reply-To", null)).isEqualTo("<parade-ok@example.com>");
        assertThat(GreenMailUtil.getBody(done)).contains("Added").contains("Parade of Lights").contains("UNDO");

        // UNDO in answer to that takes off what the approval added.
        hub.deliver(replyingTo(done.getMessageID(), MOM, GMAIL_VERIFIED, "<parade-undo@example.com>", "Re: #event",
                "undo"));
        poller.pollNow();
        assertThat(eventTitles("2027-12-01", "2027-12-31")).doesNotContain("Parade of Lights");
    }

    @Test
    void aParentsReplyWithChangesIsReadAndApplied() throws Exception {
        ScriptedReader.NEXT.set(events(
                allDay("Boat parade", "2027-11-13", MailReading.Confidence.MEDIUM, "No start time"),
                allDay("Boat parade", "2027-11-20", MailReading.Confidence.MEDIUM, "No start time")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<boats-1@example.com>", "#event", "", pdfPart()));
        poller.pollNow();
        MimeMessage confirmation = latestReplyTo(DAD);
        ScriptedReader.NEXT_REPLY.set(new ReplyReading(List.of(
                new ReplyReading.Decision(1, ReplyReading.Action.ADD,
                        timed("Boat parade", "2027-11-13", "5:30 PM", "8:00 PM", MailReading.Confidence.MEDIUM, "Mom")),
                new ReplyReading.Decision(2, ReplyReading.Action.TURN_DOWN,
                        allDay("Boat parade", "2027-11-20", MailReading.Confidence.MEDIUM, ""))), ""));

        hub.deliver(replyingTo(confirmation.getMessageID(), DAD, GMAIL_VERIFIED, "<boats-fix@example.com>",
                "Re: #event", "Only the 13th, it starts at 5:30, for Mom\n\n"
                        + "On Sun, Nov 1, 2026 at 9:24 AM <hub@localhost> wrote:\n> 1. Boat parade"));
        poller.pollNow();

        // The reader is given the parent's own words and the waiting events in the confirmation's order.
        ReplyRequest asked = ScriptedReader.LAST_REPLY.get();
        assertThat(asked.text()).isEqualTo("Only the 13th, it starts at 5:30, for Mom");
        assertThat(asked.events()).extracting(listed -> listed.event().date())
                .containsExactly("2027-11-13", "2027-11-20");
        assertThat(eventDates("2027-11-01", "2027-11-30", "Boat parade")).containsExactly("2027-11-13");
        assertThat(eventStart("2027-11-01", "2027-11-30", "Boat parade")).isEqualTo("5:30 PM");
        assertThat(eventMember("2027-11-01", "2027-11-30", "Boat parade")).isEqualTo(memberId("Mom"));
        assertThat(GreenMailUtil.getBody(latestReplyTo(DAD))).contains("Added").contains("Turned down");
    }

    @Test
    void replyingNoTurnsTheWaitingEventsDown() throws Exception {
        ScriptedReader.NEXT.set(events(allDay("Book fair", "2027-09-14", MailReading.Confidence.LOW, "Which week?")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<books-1@example.com>", "Book fair", "", pdfPart()));
        poller.pollNow();
        MimeMessage confirmation = latestReplyTo(DAD);
        int readerCalls = ScriptedReader.CALLS.get();

        hub.deliver(replyingTo(confirmation.getMessageID(), DAD, GMAIL_VERIFIED, "<books-no@example.com>",
                "Re: Book fair", "No thanks\n\nSent from my iPhone"));
        poller.pollNow();

        assertThat(ScriptedReader.CALLS.get()).isEqualTo(readerCalls);
        assertThat(eventTitles("2027-09-01", "2027-09-30")).doesNotContain("Book fair");
        assertThat(GreenMailUtil.getBody(latestReplyTo(DAD))).contains("Turned down").contains("Book fair");
        mockMvc.perform(get("/api/inbox").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.imports[?(@.title == 'Book fair')].status").value("REJECTED"));
    }

    @Test
    void onlyAParentCanDecideByEmail() throws Exception {
        ScriptedReader.NEXT.set(events(allDay("Bake sale", "2027-10-09", MailReading.Confidence.MEDIUM, "No time")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<bake-1@example.com>", "Bake sale", "", pdfPart()));
        poller.pollNow();
        MimeMessage confirmation = latestReplyTo(DAD);

        hub.deliver(replyingTo(confirmation.getMessageID(), KID, GMAIL_VERIFIED, "<bake-kid@example.com>",
                "Re: Bake sale", "approved"));
        poller.pollNow();

        assertThat(eventTitles("2027-10-01", "2027-10-31")).doesNotContain("Bake sale");
        assertThat(GreenMailUtil.getBody(latestReplyTo(KID))).containsIgnoringCase("only a parent");
        mockMvc.perform(get("/api/inbox").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.imports[?(@.title == 'Bake sale')].status").value("PENDING"));
    }

    @Test
    void withoutAReaderAChangeIsNotGuessedAndTheParentIsTold() throws Exception {
        ScriptedReader.NEXT.set(events(allDay("Science fair", "2027-08-19", MailReading.Confidence.MEDIUM, "No time")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<science-1@example.com>", "Science fair", "", pdfPart()));
        poller.pollNow();
        MimeMessage confirmation = latestReplyTo(DAD);
        ScriptedReader.AVAILABLE.set(false);

        hub.deliver(replyingTo(confirmation.getMessageID(), DAD, GMAIL_VERIFIED, "<science-6pm@example.com>",
                "Re: Science fair", "Make it 6 PM"));
        poller.pollNow();

        assertThat(eventTitles("2027-08-01", "2027-08-31")).doesNotContain("Science fair");
        assertThat(GreenMailUtil.getBody(latestReplyTo(DAD))).contains("APPROVED").contains("app");
    }

    @Test
    void aMessageWithNothingToAddIsSetAsideAndTheSenderTold() throws Exception {
        ScriptedReader.NEXT.set(new MailReading(MailReading.Kind.NOTHING, List.of(), emptyRecipe(),
                "A thank-you note"));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<note-1@example.com>", "Thanks", "Thanks for dinner!"));

        poller.pollNow();

        assertThat(count("FamilyHub-Unprocessed")).isEqualTo(1);
        assertThat(GreenMailUtil.getBody(latestReplyTo(DAD))).containsIgnoringCase("nothing to add");
    }

    @Test
    void withoutAReaderAMessageWithWordsIsSetAsideUnread() throws Exception {
        ScriptedReader.AVAILABLE.set(false);
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<flyer-4@example.com>", "Field trip", "Permission slip"));

        poller.pollNow();

        assertThat(ScriptedReader.CALLS.get()).isZero();
        assertThat(count("FamilyHub-Unprocessed")).isEqualTo(1);
    }

    @Test
    void whyTheReaderCannotReadShowsInTheInboxStatus() throws Exception {
        ScriptedReader.PROBLEM.set("Flyers and recipes are waiting: the Claude reader is not signed in");
        poller.pollNow();

        mockMvc.perform(get("/api/inbox").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lastError")
                        .value("Flyers and recipes are waiting: the Claude reader is not signed in"));

        ScriptedReader.PROBLEM.set(null);
        mockMvc.perform(get("/api/inbox").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.data.lastError").doesNotExist());
    }

    @Test
    void aBusyReaderLeavesTheMessageForTheNextReading() throws Exception {
        ScriptedReader.FAIL_ONCE.set(new MailReaderException("overloaded", true, null));
        ScriptedReader.NEXT.set(events(
                timed("Recital", "2027-05-02", "3:00 PM", "4:00 PM", MailReading.Confidence.HIGH, "")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<flyer-5@example.com>", "Recital", "Sunday", pdfPart()));

        poller.pollNow();
        assertThat(count("INBOX")).isEqualTo(1);
        assertThat(eventTitles("2027-05-01", "2027-05-31")).doesNotContain("Recital");

        poller.pollNow();
        assertThat(count("INBOX")).isZero();
        assertThat(eventTitles("2027-05-01", "2027-05-31")).contains("Recital");
    }

    @Test
    void aRecipeInAnEmailJoinsTheLibraryAndUndoTakesItOut() throws Exception {
        ScriptedReader.NEXT.set(recipe("Lemon chicken traybake", "",
                List.of("4 chicken thighs", "2 lemons", "1 tbsp olive oil"),
                List.of("Heat the oven to 200C.", "Roast everything for 40 minutes.")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<recipe-1@example.com>", "Try this #recipe",
                "Grandma's lemon chicken: 4 chicken thighs, 2 lemons..."));

        poller.pollNow();

        assertThat(recipeTitles()).contains("Lemon chicken traybake");
        MimeMessage reply = latestReplyTo(DAD);
        assertThat(GreenMailUtil.getBody(reply)).contains("Lemon chicken traybake").contains("UNDO");

        hub.deliver(replyingTo(reply.getMessageID(), DAD, GMAIL_VERIFIED, "<recipe-undo@example.com>",
                "Re: Try this", "undo"));
        poller.pollNow();
        assertThat(recipeTitles()).doesNotContain("Lemon chicken traybake");
    }

    @Test
    void aRecipeLinkThatCannotBeReadFallsBackToWhatTheEmailSaid() throws Exception {
        // .invalid never resolves, so the page import fails as a blocked site's would.
        ScriptedReader.NEXT.set(recipe("Pancakes", "https://recipes.invalid/pancakes",
                List.of("1 cup flour", "1 egg", "1 cup milk"), List.of("Whisk.", "Fry.")));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<recipe-2@example.com>", "Pancakes",
                "https://recipes.invalid/pancakes - 1 cup flour, 1 egg, 1 cup milk"));

        poller.pollNow();

        assertThat(recipeTitles()).contains("Pancakes");
    }

    @Test
    void aRecipeLinkWithNothingElseToGoOnIsSetAsideAndTheSenderTold() throws Exception {
        ScriptedReader.NEXT.set(recipe("", "https://recipes.invalid/soup", List.of(), List.of()));
        hub.deliver(mail(DAD, GMAIL_VERIFIED, "<recipe-3@example.com>", "Soup",
                "https://recipes.invalid/soup"));

        poller.pollNow();

        assertThat(count("FamilyHub-Unprocessed")).isEqualTo(1);
        assertThat(GreenMailUtil.getBody(latestReplyTo(DAD))).containsIgnoringCase("could not read the recipe");
    }

    // ------------------------------------------------------------- helpers

    private static MailReading recipe(String title, String url, List<String> ingredients, List<String> steps) {
        return new MailReading(MailReading.Kind.RECIPE, List.of(),
                new MailReading.ReadRecipe(title, "4", ingredients, steps, List.of("dinner"), url), "A recipe");
    }

    private List<String> recipeTitles() throws Exception {
        return JsonPath.read(mockMvc.perform(get("/api/recipes").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data[*].title");
    }

    private static MailReading events(MailReading.ReadEvent... events) {
        return new MailReading(MailReading.Kind.EVENTS, List.of(events), emptyRecipe(), "A flyer");
    }

    private static MailReading.ReadRecipe emptyRecipe() {
        return new MailReading.ReadRecipe("", "", List.of(), List.of(), List.of(), "");
    }

    private static MailReading.ReadEvent timed(String title, String date, String start, String end,
                                               MailReading.Confidence confidence, String person) {
        return new MailReading.ReadEvent(title, date, "", false, start, end, "",
                person.isEmpty() ? List.of() : List.of(person), confidence, "");
    }

    private static MailReading.ReadEvent allDay(String title, String date, MailReading.Confidence confidence,
                                                String uncertainty) {
        return new MailReading.ReadEvent(title, date, "", true, "", "", "", List.of(), confidence, uncertainty);
    }

    // The calendar as the wall reads it: from the cache of Google, in the family's zone.
    private List<com.familyhub.demo.dto.calendar.CalendarEventResponse> events(String from, String to) {
        return calendarQuery.eventsFor(familyRepository.findByUsername(FAMILY).orElseThrow(),
                java.time.LocalDate.parse(from), java.time.LocalDate.parse(to), null);
    }

    private java.util.stream.Stream<com.familyhub.demo.dto.calendar.CalendarEventResponse> titled(String from,
                                                                                                String to, String title) {
        return events(from, to).stream().filter(event -> event.title().equals(title));
    }

    private static java.time.ZonedDateTime local(com.familyhub.demo.dto.calendar.CalendarEventResponse event) {
        return java.time.Instant.parse(event.start()).atZone(java.time.ZoneId.of("America/Los_Angeles"));
    }

    @Autowired
    private com.familyhub.demo.google.FakeGoogleCalendarGateway google;

    /** What the family's calendar in (the fake) Google holds. */
    private List<String> googleTitles() {
        return google.events("family-" + familyRepository.findByUsername(FAMILY).orElseThrow().getId()
                        + "@group.calendar.google.com").stream()
                .map(com.google.api.services.calendar.model.Event::getSummary).toList();
    }

    private List<String> eventTitles(String from, String to) {
        return events(from, to).stream().map(com.familyhub.demo.dto.calendar.CalendarEventResponse::title).toList();
    }

    private String eventMember(String from, String to, String title) {
        return titled(from, to, title).findFirst().orElseThrow().memberIds().getFirst().toString();
    }

    private List<String> eventDates(String from, String to, String title) {
        return titled(from, to, title)
                .map(event -> event.allDay() ? event.start() : local(event).toLocalDate().toString())
                .toList();
    }

    private String eventStart(String from, String to, String title) {
        return local(titled(from, to, title).findFirst().orElseThrow())
                .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH));
    }

    private String memberId(String name) throws Exception {
        List<String> ids = JsonPath.read(mockMvc.perform(get("/api/family").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString(), "$.data.members[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }

    /** A message's text as its reader sees it, without the mail encoding's line wrapping. */
    private static String text(MimeMessage message) throws Exception {
        return message.getContent().toString();
    }

    /** The newest message the inbox sent to this address. */
    private MimeMessage latestReplyTo(String address) throws Exception {
        greenMail.waitForIncomingEmail(5000, 1);
        MimeMessage latest = null;
        for (MimeMessage message : greenMail.getReceivedMessagesForDomain(address)) {
            if (message.getFrom()[0].toString().contains("hub@localhost")) {
                latest = message;
            }
        }
        assertThat(latest).as("a reply to " + address).isNotNull();
        return latest;
    }

    private static MimeBodyPart pdfPart() throws Exception {
        MimeBodyPart part = new MimeBodyPart();
        part.setDataHandler(new DataHandler(new ByteArrayDataSource("%PDF-1.4 flyer".getBytes(), "application/pdf")));
        part.setFileName("flyer.pdf");
        return part;
    }

    private String signIn() throws Exception {
        if (familyRepository.findByUsername(FAMILY).isEmpty()) {
            String registered = mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username": "%s", "password": "%s", "familyName": "Inbox Family",
                                     "members": [{"name": "Dad", "color": "teal", "email": "%s"},
                                                 {"name": "Mom", "color": "coral", "email": "%s"},
                                                 {"name": "Kid", "color": "green", "email": "%s"}],
                                     "timezone": "America/Los_Angeles", "starterRecipes": false}
                                    """.formatted(FAMILY, PASSWORD, DAD, MOM, KID)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            // A kid with an address of their own may send to the inbox, but not decide for it.
            List<String> kidIds = JsonPath.read(registered, "$.data.family.members[?(@.name == 'Kid')].id");
            mockMvc.perform(put("/api/family/members/{id}/role", kidIds.getFirst())
                            .header("Authorization", "Bearer " + JsonPath.read(registered, "$.data.token"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\": \"KID\", \"password\": \"" + PASSWORD + "\"}"))
                    .andExpect(status().isOk());
        }
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"" + FAMILY + "\", \"password\": \"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    private String detailOf(String messageId) {
        Family family = familyRepository.findByUsername(FAMILY).orElseThrow();
        return messageRepository.findByFamilyAndMessageId(family, messageId).orElseThrow().getDetail();
    }

    private int photoCount() throws Exception {
        List<?> photos = JsonPath.read(mockMvc.perform(get("/api/photos").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data");
        return photos.size();
    }

    private static MimeMessage mail(String from, String authenticationResults, String messageId, String subject,
                                    String text, MimeBodyPart... attachments) throws Exception {
        return replyingTo(null, from, authenticationResults, messageId, subject, text, attachments);
    }

    private static MimeMessage replyingTo(String inReplyTo, String from, String authenticationResults,
                                          String messageId, String subject, String text,
                                          MimeBodyPart... attachments) throws Exception {
        MimeMessage message = new KeepsItsId();
        message.setFrom(new InternetAddress(from));
        message.setRecipients(Message.RecipientType.TO, "hub@localhost");
        message.setSubject(subject);
        message.setHeader("Message-ID", messageId);
        if (authenticationResults != null) {
            message.setHeader("Authentication-Results", authenticationResults);
        }
        if (inReplyTo != null) {
            message.setHeader("In-Reply-To", inReplyTo);
        }
        List<MimeBodyPart> parts = new ArrayList<>();
        MimeBodyPart body = new MimeBodyPart();
        body.setText(text, "UTF-8");
        parts.add(body);
        parts.addAll(List.of(attachments));
        message.setContent(new MimeMultipart(parts.toArray(MimeBodyPart[]::new)));
        return message;
    }

    private static MimeBodyPart jpegPart(String name, byte[] bytes) throws Exception {
        MimeBodyPart part = new MimeBodyPart();
        part.setDataHandler(new DataHandler(new ByteArrayDataSource(bytes, "image/jpeg")));
        part.setFileName(name);
        return part;
    }

    private static byte[] jpeg(int width, int height) throws Exception {
        BufferedImage picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = picture.createGraphics();
        g.setColor(new Color(0x2f, 0x82, 0x7f));
        g.fillRect(0, 0, width, height);
        g.setColor(new Color(0xff, 0xd2, 0x3f));
        g.fillOval(width / 4, height / 4, width / 2, height / 2);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(picture, "jpg", out);
        return out.toByteArray();
    }

    private int count(String folderName) throws Exception {
        Session session = Session.getInstance(new Properties());
        try (Store store = session.getStore("imap")) {
            store.connect("localhost", ServerSetupTest.IMAP.getPort(), "hub", "secret");
            Folder folder = store.getFolder(folderName);
            if (!folder.exists()) {
                return 0;
            }
            folder.open(Folder.READ_ONLY);
            try {
                return folder.getMessageCount();
            } finally {
                folder.close(false);
            }
        }
    }

    /** GreenMail's deliver() saves the message, which would replace its Message-ID. */
    private static final class KeepsItsId extends MimeMessage {
        KeepsItsId() {
            super(Session.getInstance(new Properties()));
        }

        @Override
        protected void updateMessageID() {
            // Keep the Message-ID the test set, as a real sender's message keeps its own.
        }
    }
}
