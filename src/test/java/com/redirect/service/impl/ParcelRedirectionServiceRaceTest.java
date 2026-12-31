package com.redirect.service.impl;

import com.redirect.dto.ReceiptDto;
import com.redirect.entity.ParcelEntity;
import com.redirect.entity.ParcelStatus;
import com.redirect.entity.PickupPointEntity;
import com.redirect.exceptions.ParcelNotEligibleException;
import com.redirect.exceptions.PointFullException;
import com.redirect.mapper.RedirectionMapper;
import com.redirect.repository.InitialData;
import com.redirect.repository.RedirectionRepository;
import com.redirect.service.ParcelRedirectionService;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Timeout;
import org.mapstruct.factory.Mappers;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Races are repeated because a single run could pass by luck. */
@Timeout(10)
class ParcelRedirectionServiceRaceTest {

    private static final int THREADS = 16;
    private static final int REPETITIONS = 50;

    @RepeatedTest(REPETITIONS)
    void onlyOneParcelGetsTheLastSlot() throws Exception {
        RedirectionRepository repository = repository(THREADS, point("X", 1));
        ParcelRedirectionService service = serviceFor(repository);

        List<Object> results = runTogether(IntStream.range(0, THREADS)
                .<Callable<ReceiptDto>>mapToObj(i -> () -> service.confirm("U", "P" + i, "X", "key-" + i))
                .toList());

        assertThat(results).filteredOn(ReceiptDto.class::isInstance).hasSize(1);
        assertThat(results).filteredOn(PointFullException.class::isInstance).hasSize(THREADS - 1);
        assertThat(slots(repository, "X")).isZero();
        assertThat(IntStream.range(0, THREADS)
                .mapToObj(i -> repository.findParcel("P" + i).orElseThrow().status()))
                .filteredOn(ParcelStatus.REDIRECTED::equals).hasSize(1);
    }

    @RepeatedTest(REPETITIONS)
    void oneParcelIsRedirectedToOnlyOneOfTwoPoints() throws Exception {
        RedirectionRepository repository = repository(1, point("X", 5), point("Y", 5));
        ParcelRedirectionService service = serviceFor(repository);

        List<Object> results = runTogether(List.of(
                () -> service.confirm("U", "P0", "X", "key-x"),
                () -> service.confirm("U", "P0", "Y", "key-y")));

        assertThat(results).filteredOn(ReceiptDto.class::isInstance).hasSize(1);
        assertThat(results).filteredOn(ParcelNotEligibleException.class::isInstance).hasSize(1);
        assertThat(slots(repository, "X") + slots(repository, "Y")).isEqualTo(9);
    }

    @RepeatedTest(REPETITIONS)
    void identicalParallelRequestsGetOneReceiptAndTakeOneSlot() throws Exception {
        RedirectionRepository repository = repository(1, point("X", THREADS));
        ParcelRedirectionService service = serviceFor(repository);

        List<Object> results = runTogether(IntStream.range(0, THREADS)
                .<Callable<ReceiptDto>>mapToObj(i -> () -> service.confirm("U", "P0", "X", "key"))
                .toList());

        assertThat(results).hasSize(THREADS).hasOnlyElementsOfType(ReceiptDto.class);
        assertThat(results.stream().distinct()).hasSize(1);
        assertThat(slots(repository, "X")).isEqualTo(THREADS - 1);
    }

    /** Starts all calls at the same moment. Each result is a receipt or the exception thrown by the call. */
    private static List<Object> runTogether(List<Callable<ReceiptDto>> calls) throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(calls.size());
        try {
            CyclicBarrier start = new CyclicBarrier(calls.size());
            List<Callable<ReceiptDto>> synchronizedCalls = calls.stream()
                    .<Callable<ReceiptDto>>map(call -> () -> {
                        start.await();
                        return call.call();
                    })
                    .toList();
            return executor.invokeAll(synchronizedCalls).stream()
                    .map(ParcelRedirectionServiceRaceTest::resultOf)
                    .toList();
        } finally {
            executor.shutdownNow();
        }
    }

    private static Object resultOf(Future<ReceiptDto> future) {
        try {
            return future.get();
        } catch (ExecutionException e) {
            return e.getCause();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static RedirectionRepository repository(int parcelCount, PickupPointEntity... points) {
        return new RedirectionRepository(new InitialData(
                IntStream.range(0, parcelCount)
                        .mapToObj(i -> new ParcelEntity("P" + i, "U", "PL", 1000, ParcelStatus.IN_TRANSIT))
                        .toList(),
                List.of(points)));
    }

    private static PickupPointEntity point(String id, int slots) {
        return new PickupPointEntity(id, "PL", 5000, slots, 100);
    }

    private static int slots(RedirectionRepository repository, String pointId) {
        return repository.findPoint(pointId).orElseThrow().slots();
    }

    private static ParcelRedirectionService serviceFor(RedirectionRepository repository) {
        return new ParcelRedirectionServiceImpl(
                repository, new PickupPointSelectionServiceImpl(), Mappers.getMapper(RedirectionMapper.class));
    }
}
