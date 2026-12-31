package com.redirect.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.redirect.dto.PickupPointDto;
import com.redirect.dto.ReceiptDto;
import com.redirect.entity.ParcelEntity;
import com.redirect.entity.ParcelStatus;
import com.redirect.entity.PickupPointEntity;
import com.redirect.exceptions.IdempotencyKeyConflictException;
import com.redirect.exceptions.ParcelNotEligibleException;
import com.redirect.exceptions.ParcelNotFoundException;
import com.redirect.exceptions.PointFullException;
import com.redirect.exceptions.PointNotEligibleException;
import com.redirect.exceptions.PointNotFoundException;
import com.redirect.mapper.RedirectionMapper;
import com.redirect.repository.InitialData;
import com.redirect.repository.RedirectionRepository;
import com.redirect.service.ParcelRedirectionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/** Every test starts with fresh data from parcels.json. */
class ParcelRedirectionServiceImplTest {

    private final RedirectionRepository repository =
            new RedirectionRepository(new ObjectMapper(), new ClassPathResource("parcels.json"));
    private final ParcelRedirectionService service = serviceFor(repository);

    @Test
    void taskExample() {
        assertThat(service.findOptions("U1", "P1")).extracting(PickupPointDto::id).containsExactly("A", "B");

        service.confirm("U2", "P2", "A", "key-u2");
        PointFullException full = confirmFullPoint("key-1");
        assertThat(full.getSuggestion()).map(PickupPointDto::id).contains("B");

        ReceiptDto receipt = service.confirm("U1", "P1", "B", "key-2");
        ReceiptDto retry = service.confirm("U1", "P1", "B", "key-2");

        assertThat(retry).isEqualTo(receipt);
        assertThat(slots("B")).isEqualTo(1);
    }

    @Test
    void unknownAndForeignParcelGiveTheSameError() {
        assertThatThrownBy(() -> service.findOptions("U1", "UNKNOWN"))
                .isInstanceOf(ParcelNotFoundException.class).hasMessage("Parcel not found.");
        assertThatThrownBy(() -> service.findOptions("U1", "P2"))
                .isInstanceOf(ParcelNotFoundException.class).hasMessage("Parcel not found.");
    }

    @Test
    void searchRejectsDeliveredParcel() {
        assertThatThrownBy(() -> service.findOptions("U1", "P3"))
                .isInstanceOf(ParcelNotEligibleException.class).hasMessageContaining("DELIVERED");
    }

    @Test
    void successTakesOneSlotRedirectsParcelAndReturnsReceipt() {
        ReceiptDto receipt = service.confirm("U1", "P1", "B", "key");

        assertThat(receipt.confirmationId()).isNotNull();
        assertThat(receipt.parcelId()).isEqualTo("P1");
        assertThat(receipt.pointId()).isEqualTo("B");
        assertThat(slots("B")).isEqualTo(1);
        assertThat(status("P1")).isEqualTo(ParcelStatus.REDIRECTED);
    }

    @Test
    void keyFromFailedAttemptCanBeUsedAgain() {
        assertThatThrownBy(() -> service.confirm("U1", "P1", "C", "key"))
                .isInstanceOf(PointNotEligibleException.class);

        assertThat(service.confirm("U1", "P1", "B", "key").pointId()).isEqualTo("B");
    }

    @Test
    void twoCallersCanUseTheSameKey() {
        ReceiptDto first = service.confirm("U1", "P1", "B", "key");
        ReceiptDto second = service.confirm("U2", "P2", "B", "key");

        assertThat(second.parcelId()).isEqualTo("P2");
        assertThat(second.confirmationId()).isNotEqualTo(first.confirmationId());
        assertThat(slots("B")).isZero();
    }

    @Test
    void callerCannotObtainAnotherCallersReceipt() {
        service.confirm("U1", "P1", "B", "key");

        assertThatThrownBy(() -> service.confirm("U2", "P1", "B", "key"))
                .isInstanceOf(ParcelNotFoundException.class).hasMessage("Parcel not found.");
    }

    /** Ownership is checked before the key: a conflict would reveal that the parcel exists. */
    @Test
    void usedKeyWithAnotherCallersParcelIsNotFound() {
        service.confirm("U1", "P1", "B", "key");

        assertThatThrownBy(() -> service.confirm("U1", "P2", "B", "key"))
                .isInstanceOf(ParcelNotFoundException.class).hasMessage("Parcel not found.");
    }

    /** The status is checked before the point. */
    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN", "C", "E"})
    void deliveredParcelIsRejectedWhateverThePoint(String pointId) {
        assertThatThrownBy(() -> service.confirm("U1", "P3", pointId, "key"))
                .isInstanceOf(ParcelNotEligibleException.class);
    }

    @Test
    void sameKeyWithDifferentInputIsConflict() {
        ReceiptDto receipt = service.confirm("U1", "P1", "B", "key");

        assertThatThrownBy(() -> service.confirm("U1", "P1", "A", "key"))
                .isInstanceOf(IdempotencyKeyConflictException.class);
        assertThatThrownBy(() -> service.confirm("U1", "P3", "B", "key"))
                .isInstanceOf(IdempotencyKeyConflictException.class);

        assertThat(service.confirm("U1", "P1", "B", "key")).isEqualTo(receipt);
        assertThat(slots("A")).isEqualTo(1);
        assertThat(slots("B")).isEqualTo(1);
        assertThat(status("P3")).isEqualTo(ParcelStatus.DELIVERED);
    }

    @Test
    void newKeyForRedirectedParcelIsRejectedAndChangesNothing() {
        service.confirm("U1", "P1", "B", "key");

        assertThatThrownBy(() -> service.confirm("U1", "P1", "B", "new-key"))
                .isInstanceOf(ParcelNotEligibleException.class).hasMessageContaining("REDIRECTED");

        assertThat(slots("B")).isEqualTo(1);
        assertThat(repository.findReceipt("U1", "new-key")).isEmpty();
    }

    /** Point E is suitable for P1 but full. Other failures are covered by the two tests above. */
    @ParameterizedTest
    @MethodSource("failures")
    void failureChangesNothing(String parcelId, String pointId, Class<? extends Exception> expected) {
        Set<PickupPointEntity> pointsBefore = Set.copyOf(repository.findAllPoints());
        List<ParcelEntity> parcelsBefore = parcels();

        assertThatThrownBy(() -> service.confirm("U1", parcelId, pointId, "key")).isInstanceOf(expected);

        assertThat(repository.findAllPoints()).containsExactlyInAnyOrderElementsOf(pointsBefore);
        assertThat(parcels()).isEqualTo(parcelsBefore);
        assertThat(repository.findReceipt("U1", "key")).isEmpty();
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                arguments("UNKNOWN", "B", ParcelNotFoundException.class),
                arguments("P2", "B", ParcelNotFoundException.class),
                arguments("P3", "B", ParcelNotEligibleException.class),
                arguments("P1", "UNKNOWN", PointNotFoundException.class),
                arguments("P1", "C", PointNotEligibleException.class),
                arguments("P1", "D", PointNotEligibleException.class),
                arguments("P1", "E", PointFullException.class));
    }

    @Test
    void unsuitablePointIsReportedAsUnsuitableEvenWhenFull() {
        ParcelRedirectionService customService = serviceFor(new RedirectionRepository(new InitialData(
                List.of(new ParcelEntity("P", "U", "PL", 1000, ParcelStatus.IN_TRANSIT)),
                List.of(new PickupPointEntity("X", "DE", 5000, 0, 100)))));

        assertThatThrownBy(() -> customService.confirm("U", "P", "X", "key"))
                .isInstanceOf(PointNotEligibleException.class);
    }

    @Test
    void fullPointWithoutAlternativesReportsThatNoneRemain() {
        ParcelRedirectionService customService = serviceFor(new RedirectionRepository(new InitialData(
                List.of(new ParcelEntity("P", "U", "PL", 1000, ParcelStatus.IN_TRANSIT)),
                List.of(new PickupPointEntity("X", "PL", 5000, 0, 100)))));

        PointFullException full = catchThrowableOfType(PointFullException.class,
                () -> customService.confirm("U", "P", "X", "key"));

        assertThat(full).hasMessage("Pickup point X is full. No other options remain.");
        assertThat(full.getSuggestion()).isEmpty();
    }

    @Test
    void suggestedPointKeepsAllItsSlots() {
        service.confirm("U2", "P2", "A", "key-u2");

        PointFullException full = confirmFullPoint("key");

        assertThat(full).hasMessage("Pickup point A is full. The best remaining option is B.");
        assertThat(slots("B")).isEqualTo(2);
        assertThat(status("P1")).isEqualTo(ParcelStatus.IN_TRANSIT);
    }

    private PointFullException confirmFullPoint(String key) {
        return catchThrowableOfType(PointFullException.class, () -> service.confirm("U1", "P1", "A", key));
    }

    private int slots(String pointId) {
        return repository.findPoint(pointId).orElseThrow().slots();
    }

    private ParcelStatus status(String parcelId) {
        return repository.findParcel(parcelId).orElseThrow().status();
    }

    private List<ParcelEntity> parcels() {
        return Stream.of("P1", "P2", "P3").map(id -> repository.findParcel(id).orElseThrow()).toList();
    }

    private static ParcelRedirectionService serviceFor(RedirectionRepository repository) {
        return new ParcelRedirectionServiceImpl(
                repository, new PickupPointSelectionServiceImpl(), Mappers.getMapper(RedirectionMapper.class));
    }
}
