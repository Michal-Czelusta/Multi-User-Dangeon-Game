package mud.client;

import mud.common.Message;
import mud.common.MessageType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StateSequencerTest {

    static Message ev(long seq) {
        return new Message(MessageType.EVENT, seq, "kind=say\nplayer=A\ntext=" + seq);
    }

    @Test
    void inOrderMessagesAreAppliedImmediately() {
        StateSequencer s = new StateSequencer();
        assertEquals(List.of(ev(1)), s.offer(ev(1)));
        assertEquals(List.of(ev(2)), s.offer(ev(2)));
        assertEquals(2, s.lastApplied());
    }

    @Test
    void staleAndDuplicateMessagesAreRejected() {
        StateSequencer s = new StateSequencer();
        s.offer(ev(1));
        s.offer(ev(2));
        assertTrue(s.offer(ev(2)).isEmpty(), "duplikat");
        assertTrue(s.offer(ev(1)).isEmpty(), "starsza niż ostatnio zastosowana");
        assertEquals(2, s.rejected());
        assertEquals(2, s.lastApplied(), "świat się nie cofa");
    }

    @Test
    void gapIsBufferedAndReleasedInOrder() {
        StateSequencer s = new StateSequencer();
        s.offer(ev(1));
        assertTrue(s.offer(ev(3)).isEmpty());
        assertTrue(s.offer(ev(4)).isEmpty());
        assertTrue(s.offer(ev(3)).isEmpty(), "duplikat buforowanej wiadomości");
        assertEquals(2, s.buffered());
        assertEquals(List.of(ev(2), ev(3), ev(4)), s.offer(ev(2)));
        assertEquals(4, s.lastApplied());
        assertEquals(0, s.buffered());
    }

    @Test
    void messagesFarInFutureAreRejected() {
        StateSequencer s = new StateSequencer();
        assertTrue(s.offer(ev(StateSequencer.MAX_BUFFERED + 5)).isEmpty());
        assertEquals(0, s.buffered());
    }
}
