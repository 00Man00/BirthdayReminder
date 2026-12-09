package com.manleo.niannian;

import org.junit.Test;

import java.time.LocalDate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ContactProfileTest {
    @Test
    public void groupIdSurvivesEditingAndOlderContactIsStillValid() {
        Person contact = new Person();
        contact.name = "小满";
        contact.validate();
        assertNull(contact.groupId);
        contact.groupId = ContactGroup.FRIENDS_ID;
        assertEquals(contact.groupId, contact.copy().groupId);
        assertTrue(ContactGroup.DEFAULT_NAMES.contains("朋友"));
    }

    @Test
    public void preferencesAndGroupsNormalizeInputAndRejectBlankNames() {
        assertEquals("茉莉花", new ContactPreference("tag", "person", ContactPreference.Kind.LIKES, " 茉莉花 ").label());
        assertEquals("同事", new ContactGroup("group", " 同事 ", false).name());
        assertThrows(IllegalArgumentException.class,
                () -> new ContactPreference("tag", "person", ContactPreference.Kind.DISLIKES, "  "));
        assertThrows(IllegalArgumentException.class, () -> new ContactGroup("group", "  ", false));
    }

    @Test
    public void aFullLengthNoteFitsTheGiftIdeaNotesWithoutTruncation() {
        String noteText = "茉".repeat(BirthdayGift.MAX_NOTES);
        ContactNote note = new ContactNote("record", "contact", noteText, LocalDate.of(2026, 12, 8), 1, false);
        GiftIdea idea = new GiftIdea("gift", "茉莉花", null, "", "", note.personId(),
                note.text(), 2, GiftIdea.Status.CONSIDERING, false, null);
        assertEquals(note.text(), idea.notes());
        assertEquals(note.personId(), idea.personId());
        assertThrows(IllegalArgumentException.class,
                () -> new ContactNote("record", "contact", noteText + "花", note.date(), 1, false));
    }
}
