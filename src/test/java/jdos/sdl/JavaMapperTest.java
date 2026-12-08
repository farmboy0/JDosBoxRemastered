package jdos.sdl;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;

import jdos.gui.KeyboardKey;
import jdos.gui.Mapper;
import jdos.hardware.Pic;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class JavaMapperTest {
    private File tempDir;
    private String oldMapperFile;
    private Pic.Pic_queue oldPicQueue;

    @Before
    public void setUp() throws IOException {
        // JavaMapper state is process wide; start every test from a rebuilt default layout.
        // The mapper file is redirected to a throw-away directory so tests never touch the real one.
        tempDir = Files.createTempDirectory("javamapper-test").toFile();
        oldMapperFile = JavaMapper.mapperfile;
        JavaMapper.mapperfile = new File(tempDir, "mapper.txt").getAbsolutePath();
        // Activating a key bind reaches the keyboard controller, which schedules through the PIC.
        oldPicQueue = Pic.pic_queue;
        if (Pic.pic_queue == null)
            Pic.pic_queue = new Pic.Pic_queue();
        // Active modifiers survive MAPPER_Init, so leaked modifier state from an earlier test would skew the chords.
        JavaMapper.mapper.mods = 0;
        JavaMapper.MAPPER_Init();
    }

    @After
    public void tearDown() throws IOException {
        Files.deleteIfExists(new File(tempDir, "mapper.txt").toPath());
        Files.deleteIfExists(tempDir.toPath());
        JavaMapper.mapperfile = oldMapperFile;
        JavaMapper.mapper.mods = 0;
        Pic.pic_queue = oldPicQueue;
    }

    private static File mapperFile() {
        return new File(JavaMapper.mapperfile);
    }

    private static boolean isEventLine(String line, String eventName) {
        return line.equals(eventName) || line.startsWith(eventName + " ");
    }

    private static String lineFor(String binds, String eventName) {
        for (String line : binds.split("\n")) {
            if (isEventLine(line, eventName))
                return line;
        }
        return null;
    }

    private static int countLinesFor(String binds, String eventName) {
        int count = 0;
        for (String line : binds.split("\n")) {
            if (isEventLine(line, eventName))
                count++;
        }
        return count;
    }

    private static int countBinds(String eventLine) {
        if (eventLine == null)
            return 0;
        int quotes = eventLine.length() - eventLine.replace("\"", "").length();
        return quotes / 2;
    }

    private static NativeKeyEvent pressed(int keyCode, int location) {
        return new NativeKeyEvent(NativeKeyEvent.NATIVE_KEY_PRESSED, 0, keyCode, keyCode,
            NativeKeyEvent.CHAR_UNDEFINED, location);
    }

    private static NativeKeyEvent released(int keyCode, int location) {
        return new NativeKeyEvent(NativeKeyEvent.NATIVE_KEY_RELEASED, 0, keyCode, keyCode,
            NativeKeyEvent.CHAR_UNDEFINED, location);
    }

    @Test
    public void testRegisteredHandlerGetsDefaultBind() {
        String event = "test1event";
        JavaMapper.MAPPER_AddHandler(pressed -> {
        }, NativeKeyEvent.VC_F5, Mapper.MMOD1, event, "test1button");

        JavaMapper.MAPPER_Init();

        String line = lineFor(JavaMapper.MAPPER_Binds(), "hand_" + event);
        assertNotNull("a handler registered before MAPPER_Init must keep a default bind", line);
        assertTrue("the default bind must be the handler's key plus Mod1, but was: " + line,
            line.contains("\"key " + NativeKeyEvent.VC_F5 + " mod1\""));
    }

    @Test
    public void testDefaultHandlerChordFiresHandler() {
        boolean[] fired = new boolean[1];
        String event = "test2event";
        JavaMapper.MAPPER_AddHandler(pressedFn -> fired[0] = pressedFn, NativeKeyEvent.VC_F6, Mapper.MMOD1, event,
            "test2button");

        JavaMapper.MAPPER_Init();

        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_CONTROL, NativeKeyEvent.KEY_LOCATION_RIGHT));
        assertFalse("the right modifier alone must not trigger the handler", fired[0]);

        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_F6, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertTrue("the default Mod1 chord must invoke the registered handler", fired[0]);
    }

    private void assertModChordFires(int modifierKey, int mod, int modifierLocation, String event, String button) {
        int[] hits = new int[1];
        JavaMapper.MAPPER_AddHandler(pressedFn -> {
            if (pressedFn)
                hits[0]++;
        }, NativeKeyEvent.VC_ENTER, mod, event, button);

        JavaMapper.MAPPER_Init();

        KeyboardKey.CheckEvent(pressed(modifierKey, modifierLocation));
        assertEquals("pressing the modifier must arm Mod" + mod, mod, JavaMapper.mapper.mods);
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_ENTER, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertEquals("the Mod" + mod + " chord must fire once with the modifier at location " + modifierLocation, 1,
            hits[0]);

        KeyboardKey.CheckEvent(released(NativeKeyEvent.VC_ENTER, NativeKeyEvent.KEY_LOCATION_STANDARD));
        KeyboardKey.CheckEvent(released(modifierKey, modifierLocation));
        assertEquals("releasing the modifier must disarm Mod" + mod, 0, JavaMapper.mapper.mods);
    }

    @Test
    public void testMod1ChordFiresWithLeftControl() {
        assertModChordFires(NativeKeyEvent.VC_CONTROL, Mapper.MMOD1, NativeKeyEvent.KEY_LOCATION_LEFT,
            "test12ctrlleft", "test12ctrlleftbutton");
    }

    @Test
    public void testMod1ChordFiresWithRightControl() {
        assertModChordFires(NativeKeyEvent.VC_CONTROL, Mapper.MMOD1, NativeKeyEvent.KEY_LOCATION_RIGHT,
            "test12ctrlright", "test12ctrlrightbutton");
    }

    @Test
    public void testMod2ChordFiresWithLeftAlt() {
        assertModChordFires(NativeKeyEvent.VC_ALT, Mapper.MMOD2, NativeKeyEvent.KEY_LOCATION_LEFT,
            "test12altleft", "test12altleftbutton");
    }

    @Test
    public void testMod2ChordFiresWithRightAlt() {
        assertModChordFires(NativeKeyEvent.VC_ALT, Mapper.MMOD2, NativeKeyEvent.KEY_LOCATION_RIGHT,
            "test12altright", "test12altrightbutton");
    }

    @Test
    public void testDefaultModifierBindsCoverBothKeySides() throws IOException {
        File mapper = mapperFile();
        Files.deleteIfExists(mapper.toPath());

        JavaMapper.MAPPER_Init();

        String emitted = Files.readString(mapper.toPath(), StandardCharsets.UTF_8);
        assertModifierCoversBothSides(emitted, "mod_1", NativeKeyEvent.VC_CONTROL);
        assertModifierCoversBothSides(emitted, "mod_2", NativeKeyEvent.VC_ALT);
    }

    private static void assertModifierCoversBothSides(String binds, String eventName, int key) {
        String line = lineFor(binds, eventName);
        assertNotNull("the emitted config must contain " + eventName, line);
        assertTrue(eventName + " must be bindable to the left key, but was: " + line,
            line.contains("\"key " + key + " left\""));
        assertTrue(eventName + " must be bindable to the right key, but was: " + line,
            line.contains("\"key " + key + " right\""));
    }

    @Test
    public void testReleasingLeftAltDisarmsMod2() {
        int[] hits = new int[1];
        String event = "test13releasealt";
        JavaMapper.MAPPER_AddHandler(pressedFn -> {
            if (pressedFn)
                hits[0]++;
        }, NativeKeyEvent.VC_ENTER, Mapper.MMOD2, event, "test13releasealtbutton");

        JavaMapper.MAPPER_Init();

        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_ALT, NativeKeyEvent.KEY_LOCATION_LEFT));
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_ENTER, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertEquals("armed left Alt must fire the Mod2 chord once", 1, hits[0]);

        KeyboardKey.CheckEvent(released(NativeKeyEvent.VC_ENTER, NativeKeyEvent.KEY_LOCATION_STANDARD));
        KeyboardKey.CheckEvent(released(NativeKeyEvent.VC_ALT, NativeKeyEvent.KEY_LOCATION_LEFT));
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_ENTER, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertEquals("releasing left Alt must disarm Mod2", 1, hits[0]);

        KeyboardKey.CheckEvent(released(NativeKeyEvent.VC_ENTER, NativeKeyEvent.KEY_LOCATION_STANDARD));
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_ALT, NativeKeyEvent.KEY_LOCATION_LEFT));
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_ENTER, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertEquals("re-arming left Alt must fire the Mod2 chord again", 2, hits[0]);
    }

    @Test
    public void testFunctionKeysTranslateToTheirOwnNativeCodes() {
        int[] mapKeys = { Mapper.MapKeys.MK_f1, Mapper.MapKeys.MK_f2, Mapper.MapKeys.MK_f3, Mapper.MapKeys.MK_f4,
            Mapper.MapKeys.MK_f5, Mapper.MapKeys.MK_f6, Mapper.MapKeys.MK_f7, Mapper.MapKeys.MK_f8,
            Mapper.MapKeys.MK_f9, Mapper.MapKeys.MK_f10, Mapper.MapKeys.MK_f11, Mapper.MapKeys.MK_f12 };
        int[] nativeKeys = { NativeKeyEvent.VC_F1, NativeKeyEvent.VC_F2, NativeKeyEvent.VC_F3,
            NativeKeyEvent.VC_F4, NativeKeyEvent.VC_F5, NativeKeyEvent.VC_F6, NativeKeyEvent.VC_F7,
            NativeKeyEvent.VC_F8, NativeKeyEvent.VC_F9, NativeKeyEvent.VC_F10, NativeKeyEvent.VC_F11,
            NativeKeyEvent.VC_F12 };

        for (int i = 0; i < mapKeys.length; i++) {
            assertEquals("MK_f" + (i + 1) + " must translate to its own native key code", nativeKeys[i],
                KeyboardKey.translateMapKey(mapKeys[i]));
        }
    }

    @Test
    public void testF11AndF12HandlerBindsUseTheirOwnKeys() throws IOException {
        boolean[] f11Fired = new boolean[1];
        boolean[] f12Fired = new boolean[1];
        String f11Event = "test11f11";
        String f12Event = "test11f12";
        JavaMapper.MAPPER_AddHandler(pressedFn -> f11Fired[0] = pressedFn, Mapper.MapKeys.MK_f11, Mapper.MMOD1,
            f11Event, "test11f11button");
        JavaMapper.MAPPER_AddHandler(pressedFn -> f12Fired[0] = pressedFn, Mapper.MapKeys.MK_f12, Mapper.MMOD1,
            f12Event, "test11f12button");

        File mapper = mapperFile();
        Files.deleteIfExists(mapper.toPath());
        JavaMapper.MAPPER_Init();

        String emitted = Files.readString(mapper.toPath(), StandardCharsets.UTF_8);
        String f11Line = lineFor(emitted, "hand_" + f11Event);
        assertNotNull("the emitted config must contain the F11 handler bind", f11Line);
        assertTrue("F11 must bind to its own native key code, but was: " + f11Line,
            f11Line.contains("\"key " + NativeKeyEvent.VC_F11 + " mod1\""));
        assertFalse("F11 must not bind to the key the arithmetic offset produced, but was: " + f11Line,
            f11Line.contains("\"key " + NativeKeyEvent.VC_NUM_LOCK + " mod1\""));

        String f12Line = lineFor(emitted, "hand_" + f12Event);
        assertNotNull("the emitted config must contain the F12 handler bind", f12Line);
        assertTrue("F12 must bind to its own native key code, but was: " + f12Line,
            f12Line.contains("\"key " + NativeKeyEvent.VC_F12 + " mod1\""));
        assertFalse("F12 must not bind to the key the arithmetic offset produced, but was: " + f12Line,
            f12Line.contains("\"key " + NativeKeyEvent.VC_SCROLL_LOCK + " mod1\""));

        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_CONTROL, NativeKeyEvent.KEY_LOCATION_RIGHT));
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_NUM_LOCK, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertFalse("Mod1+Num Lock must not fire the F11 handler", f11Fired[0]);
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_SCROLL_LOCK, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertFalse("Mod1+Scroll Lock must not fire the F12 handler", f12Fired[0]);

        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_F11, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertTrue("Mod1+F11 must invoke the F11 handler", f11Fired[0]);
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_F12, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertTrue("Mod1+F12 must invoke the F12 handler", f12Fired[0]);
    }

    @Test
    public void testReinitDoesNotDuplicateHandlerBinds() {
        String event = "test3event";
        JavaMapper.MAPPER_AddHandler(pressed -> {
        }, NativeKeyEvent.VC_F7, Mapper.MMOD1, event, "test3button");

        JavaMapper.MAPPER_Init();
        JavaMapper.MAPPER_Init();

        String binds = JavaMapper.MAPPER_Binds();
        assertEquals("exactly one event line expected after re-initialisation", 1,
            countLinesFor(binds, "hand_" + event));
        assertEquals("exactly one bind expected after re-initialisation", 1,
            countBinds(lineFor(binds, "hand_" + event)));
    }

    @Test
    public void testKeyAndModifierBindsSurviveInit() {
        String binds = JavaMapper.MAPPER_Binds();

        assertNotNull("key bind missing after init", lineFor(binds, "key_a"));
        assertNotNull("key bind missing after init", lineFor(binds, "key_rshift"));

        String mod1 = lineFor(binds, "mod_1");
        assertNotNull("Mod1 bind missing after init", mod1);
        assertTrue("Mod1 must arm on the left control key, but was: " + mod1,
            mod1.contains("\"key " + NativeKeyEvent.VC_CONTROL + " left\""));
        assertTrue("Mod1 must arm on the right control key, but was: " + mod1,
            mod1.contains("\"key " + NativeKeyEvent.VC_CONTROL + " right\""));

        String mod2 = lineFor(binds, "mod_2");
        assertNotNull("Mod2 bind missing after init", mod2);
        assertTrue("Mod2 must arm on the left alt key, but was: " + mod2,
            mod2.contains("\"key " + NativeKeyEvent.VC_ALT + " left\""));
        assertTrue("Mod2 must arm on the right alt key, but was: " + mod2,
            mod2.contains("\"key " + NativeKeyEvent.VC_ALT + " right\""));
    }

    @Test
    public void testInitEmitsDefaultConfigWhenAbsent() throws IOException {
        String event = "emit1event";
        JavaMapper.MAPPER_AddHandler(pressed -> {
        }, NativeKeyEvent.VC_F8, Mapper.MMOD1, event, "emit1button");

        File mapper = mapperFile();
        Files.deleteIfExists(mapper.toPath());
        assertFalse(mapper.exists());

        JavaMapper.MAPPER_Init();

        assertTrue("MAPPER_Init must emit a default mapper config when none exists", mapper.exists());
        String emitted = Files.readString(mapper.toPath(), StandardCharsets.UTF_8);
        assertEquals("the emitted config must match the generated text", JavaMapper.MAPPER_Binds(), emitted);
        assertNotNull("the emitted config must contain the handler bind", lineFor(emitted, "hand_" + event));
        for (JavaMapper.DefaultKey key : KeyboardKey.DefaultKeys) {
            assertNotNull("the emitted config must contain key_" + key.eventend,
                lineFor(emitted, "key_" + key.eventend));
        }
    }

    @Test
    public void testInitKeepsExistingMapperConfig() throws IOException {
        File mapper = mapperFile();
        String sentinel = "hand_legacy \"key 10\"\n";
        Files.writeString(mapper.toPath(), sentinel, StandardCharsets.UTF_8);

        JavaMapper.MAPPER_Init();
        JavaMapper.MAPPER_Init();

        assertEquals("an existing mapper config must never be overwritten", sentinel,
            Files.readString(mapper.toPath(), StandardCharsets.UTF_8));
    }

    @Test
    public void testMapperFileOverridesOnlyListedEvents() throws IOException {
        String overrideEvent = "test7override";
        String keptEvent = "test7kept";
        JavaMapper.MAPPER_AddHandler(pressed -> {
        }, NativeKeyEvent.VC_F9, Mapper.MMOD1, overrideEvent, "test7overridebutton");
        JavaMapper.MAPPER_AddHandler(pressed -> {
        }, NativeKeyEvent.VC_F11, Mapper.MMOD1, keptEvent, "test7keptbutton");

        String overrideFile = "hand_" + overrideEvent + " \"key " + NativeKeyEvent.VC_F10 + "\"\n" + "key_f10\n";
        File mapper = mapperFile();
        Files.writeString(mapper.toPath(), overrideFile, StandardCharsets.UTF_8);

        JavaMapper.MAPPER_Init();

        String binds = JavaMapper.MAPPER_Binds();
        String overrideLine = lineFor(binds, "hand_" + overrideEvent);
        assertNotNull("the overridden handler must keep exactly one line", overrideLine);
        assertEquals("the overridden handler must keep exactly one bind", 1, countBinds(overrideLine));
        assertTrue("the file bind must replace the default bind, but was: " + overrideLine,
            overrideLine.endsWith("\"key " + NativeKeyEvent.VC_F10 + "\""));

        String keptLine = lineFor(binds, "hand_" + keptEvent);
        assertNotNull("an unlisted handler must keep its default line", keptLine);
        assertEquals("an unlisted handler must keep exactly one default bind", 1, countBinds(keptLine));
        assertTrue("an unlisted handler must keep its default bind, but was: " + keptLine,
            keptLine.contains("\"key " + NativeKeyEvent.VC_F11 + " mod1\""));

        assertEquals("an explicitly empty event line must leave the event unbound", 0,
            countBinds(lineFor(binds, "key_f10")));
        assertEquals("no duplicate event lines expected", 1, countLinesFor(binds, "hand_" + overrideEvent));
        assertEquals("no duplicate event lines expected", 1, countLinesFor(binds, "key_f10"));

        assertEquals("loading must not rewrite the mapper file", overrideFile,
            Files.readString(mapper.toPath(), StandardCharsets.UTF_8));
    }

    @Test
    public void testBindsTextIsPureGeneratorWithoutFileIo() throws IOException {
        String binds = JavaMapper.MAPPER_Binds();

        for (JavaMapper.DefaultKey key : KeyboardKey.DefaultKeys) {
            assertNotNull("default bind missing for key_" + key.eventend,
                lineFor(binds, "key_" + key.eventend));
        }
        assertNotNull("mod_3 is part of the layout even without a default bind", lineFor(binds, "mod_3"));
        assertTrue("the text should be line oriented", binds.endsWith("\n"));

        File mapper = mapperFile();
        Files.deleteIfExists(mapper.toPath());
        JavaMapper.MAPPER_Binds();
        assertFalse("MAPPER_Binds must not write the mapper file", mapper.exists());
    }

    @Test
    public void testFileBindReplacesDefaultFiring() throws IOException {
        boolean[] fired = new boolean[1];
        String event = "test8overridefired";
        JavaMapper.MAPPER_AddHandler(pressedFn -> fired[0] = pressedFn, NativeKeyEvent.VC_F5, 0, event,
            "test8overridebutton");

        Files.writeString(mapperFile().toPath(),
            "hand_" + event + " \"key " + NativeKeyEvent.VC_F7 + "\"\n", StandardCharsets.UTF_8);

        JavaMapper.MAPPER_Init();

        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_F5, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertFalse("the replaced default bind must no longer fire the handler", fired[0]);
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_F7, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertTrue("the file bind must fire the handler", fired[0]);
    }

    @Test
    public void testHandlerRetriggersAfterReinit() {
        int[] hits = new int[1];
        String event = "test9reinitfire";
        JavaMapper.MAPPER_AddHandler(pressedFn -> {
            if (pressedFn)
                hits[0]++;
        }, NativeKeyEvent.VC_F8, Mapper.MMOD1, event, "test9reinitbutton");

        JavaMapper.MAPPER_Init();
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_CONTROL, NativeKeyEvent.KEY_LOCATION_RIGHT));
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_F8, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertEquals("the default chord must fire the handler once", 1, hits[0]);

        JavaMapper.MAPPER_Init();
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_CONTROL, NativeKeyEvent.KEY_LOCATION_RIGHT));
        KeyboardKey.CheckEvent(pressed(NativeKeyEvent.VC_F8, NativeKeyEvent.KEY_LOCATION_STANDARD));
        assertEquals("the handler must fire again after re-initialisation", 2, hits[0]);
    }

    @Test
    public void testRepeatedEventLineAppendsBinds() throws IOException {
        String event = "test10append";
        JavaMapper.MAPPER_AddHandler(pressed -> {
        }, NativeKeyEvent.VC_F4, Mapper.MMOD1, event, "test10appendbutton");

        String overrideFile = "hand_" + event + " \"key " + NativeKeyEvent.VC_F1 + " mod1\"\n"
            + "hand_" + event + " \"key " + NativeKeyEvent.VC_F2 + " mod1\"\n";
        Files.writeString(mapperFile().toPath(), overrideFile, StandardCharsets.UTF_8);

        JavaMapper.MAPPER_Init();

        String binds = JavaMapper.MAPPER_Binds();
        assertEquals("one event line per event", 1, countLinesFor(binds, "hand_" + event));
        assertEquals("a repeated event line must append the second bind, not replace the first", 2,
            countBinds(lineFor(binds, "hand_" + event)));
    }

    @Test
    public void testReinitKeepsSingleKeyAndBothModifierSides() {
        JavaMapper.MAPPER_Init();

        String binds = JavaMapper.MAPPER_Binds();
        assertEquals("key_a must stay one event line after re-init", 1, countLinesFor(binds, "key_a"));
        assertEquals("key_a must keep exactly one bind after re-init", 1, countBinds(lineFor(binds, "key_a")));
        assertEquals("mod_1 must keep a bind for each key side after re-init", 2,
            countBinds(lineFor(binds, "mod_1")));
        assertEquals("mod_2 must keep a bind for each key side after re-init", 2,
            countBinds(lineFor(binds, "mod_2")));
        assertEquals("mod_3 must stay unbound after re-init", 0, countBinds(lineFor(binds, "mod_3")));
    }
}
