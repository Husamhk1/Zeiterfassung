package timesheet.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TimeRecordTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 15);

    @Test
    void arbeitszeitIstEndeMinusStartMinusPause() {
        TimeRecord t = TimeRecord.of(1, 1, DAY, "8:0", "17:00", 60, null);
        assertEquals(Duration.ofHours(8), t.getWorkDuration());
        assertEquals(8.0, t.getWorkHours(), 0.0001);
    }

    @Test
    void minutenWerdenKorrektUmgerechnet() {
        TimeRecord t = TimeRecord.of(1, 1, DAY, "9:15", "13:45", 0, null);
        assertEquals(4.5, t.getWorkHours(), 0.0001);
    }

    @Test
    void nachtschichtUeberMitternacht() {
        TimeRecord t = TimeRecord.of(1, 1, DAY, "22:00", "6:00", 30, null);
        assertEquals(LocalDateTime.of(2026, 12, 16, 6, 0), t.getEnd());
        assertEquals(Duration.ofMinutes(7 * 60 + 30), t.getWorkDuration());
    }

    @ParameterizedTest
    @CsvSource({"8:0, 08:00", "17:00, 17:00", "9:30 PM, 21:30", "9:30 am, 09:30", "7:05:30, 07:05:30"})
    void flexibleUhrzeitEingabe(String input, String expected) {
        assertEquals(LocalTime.parse(expected), TimeRecord.parseTime(input));
    }

    @Test
    void ungueltigeUhrzeitGibtVerstaendlicheMeldung() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> TimeRecord.parseTime("acht"));
        assertEquals("Ungültige Uhrzeit: 'acht'", ex.getMessage());
    }

    @Test
    void endeVorStartWirdAbgelehnt() {
        LocalDateTime start = LocalDateTime.of(DAY, LocalTime.of(10, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new TimeRecord(1, 1, start, start.minusHours(1), Duration.ZERO, null));
    }

    @Test
    void pauseLaengerAlsAnwesenheitWirdAbgelehnt() {
        assertThrows(IllegalArgumentException.class, () -> TimeRecord.of(1, 1, DAY, "8:00", "9:00", 90, null));
    }

    @Test
    void negativePauseWirdAbgelehnt() {
        assertThrows(IllegalArgumentException.class, () -> TimeRecord.of(1, 1, DAY, "8:00", "9:00", -5, null));
    }
}
