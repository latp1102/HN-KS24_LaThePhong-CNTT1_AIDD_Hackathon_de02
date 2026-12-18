package com.lenshub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lenshub.dto.ExtendRentalRequest;
import com.lenshub.dto.ReturnRentalRequest;
import com.lenshub.exception.ApiException;
import com.lenshub.model.Device;
import com.lenshub.model.DeviceCategory;
import com.lenshub.model.ExtensionLog;
import com.lenshub.model.Rental;
import com.lenshub.model.RentalStatus;
import com.lenshub.repository.DeviceRepository;
import com.lenshub.repository.ExtensionLogRepository;
import com.lenshub.repository.RentalRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class RentalServiceTest {
  private static final String TODAY = "2026-12-21";

  private RentalRepository rentalRepository;
  private DeviceRepository deviceRepository;
  private ExtensionLogRepository extensionLogRepository;
  private RentalService service;
  private final ObjectMapper mapper = new ObjectMapper();

  @BeforeEach
  void setUp() {
    rentalRepository = mock(RentalRepository.class);
    deviceRepository = mock(DeviceRepository.class);
    extensionLogRepository = mock(ExtensionLogRepository.class);
    service = new RentalService(rentalRepository, deviceRepository, extensionLogRepository, TODAY);
  }

  private Device makeDevice(Long id, DeviceCategory category, int dailyRate, int deposit) {
    Device device = new Device();
    device.setId(id);
    device.setName("Device " + id);
    device.setCategory(category);
    device.setDailyRate(dailyRate);
    device.setDeposit(deposit);
    return device;
  }

  private Rental makeRental(
      Long id,
      Device device,
      String start,
      String end,
      int rentalFee,
      RentalStatus status) {
    Rental rental = new Rental();
    rental.setId(id);
    rental.setDevice(device);
    rental.setCustomerName("Customer " + id);
    rental.setStartDate(LocalDate.parse(start));
    rental.setEndDate(LocalDate.parse(end));
    rental.setRentalFee(rentalFee);
    rental.setDeposit(device.getDeposit());
    rental.setStatus(status);
    return rental;
  }

  @Test
  void listRentalsIncludesBoundaryEndDateAndCombinesFilters() {
    Device cam = makeDevice(1L, DeviceCategory.CAMERA, 300_000, 1_000_000);
    Device lens = makeDevice(5L, DeviceCategory.LENS, 120_000, 500_000);
    Rental r1 = makeRental(1L, cam, "2026-12-19", "2026-12-22", 1_200_000, RentalStatus.PICKED_UP);
    Rental r2 = makeRental(2L, lens, "2026-12-20", "2026-12-22", 360_000, RentalStatus.PICKED_UP);
    when(rentalRepository.findAllByOrderByIdAsc()).thenReturn(List.of(r1, r2));

    List<Rental> byDate = service.listRentals("", "", "2026-12-22");
    assertEquals(2, byDate.size());

    List<Rental> combined = service.listRentals("PICKED_UP", "CAMERA", "2026-12-22");
    assertEquals(1, combined.size());
    assertEquals(1L, combined.get(0).getId());
  }

  @Test
  void listRentalsRejectsInvalidDateOrCategoryWith400() {
    ApiException badDate = assertThrows(ApiException.class, () -> service.listRentals(null, null, "2026-13-01"));
    assertEquals(HttpStatus.BAD_REQUEST, badDate.getStatus());

    ApiException badCat = assertThrows(ApiException.class, () -> service.listRentals(null, "TRIPOD", null));
    assertEquals(HttpStatus.BAD_REQUEST, badCat.getStatus());
  }

  @Test
  void pickUpRentalValidatesStatusAndPeriod() {
    Device cam = makeDevice(1L, DeviceCategory.CAMERA, 300_000, 1_000_000);
    Rental valid = makeRental(1L, cam, "2026-12-21", "2026-12-23", 900_000, RentalStatus.RESERVED);
    Rental future = makeRental(2L, cam, "2026-12-24", "2026-12-26", 900_000, RentalStatus.RESERVED);
    when(rentalRepository.findById(1L)).thenReturn(Optional.of(valid));
    when(rentalRepository.findById(2L)).thenReturn(Optional.of(future));
    when(rentalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Rental picked = service.pickUpRental(1L);
    assertEquals(RentalStatus.PICKED_UP, picked.getStatus());

    ApiException tooEarly = assertThrows(ApiException.class, () -> service.pickUpRental(2L));
    assertEquals(HttpStatus.CONFLICT, tooEarly.getStatus());
  }

  @Test
  void extendRentalCalculates5DaysTieredFeeAndChecksOverlapBoundary() {
    Device cam = makeDevice(1L, DeviceCategory.CAMERA, 300_000, 1_000_000);
    Rental r1 = makeRental(1L, cam, "2026-12-21", "2026-12-23", 900_000, RentalStatus.RESERVED);
    when(rentalRepository.findById(1L)).thenReturn(Optional.of(r1));
    when(rentalRepository.findByDeviceIdAndStatusIn(1L, List.of(RentalStatus.RESERVED, RentalStatus.PICKED_UP)))
        .thenReturn(List.of(r1));
    when(rentalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(extensionLogRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(extensionLogRepository.findByRentalIdOrderByIdAsc(1L)).thenReturn(List.of(new ExtensionLog()));

    ExtendRentalRequest req = new ExtendRentalRequest();
    req.setNewEndDate("2026-12-28");
    Map<String, Object> result = service.extendRental(1L, req);

    assertEquals(1_380_000, result.get("fee"));
    assertEquals(1, r1.getExtensionCount());
    assertEquals(1_380_000, r1.getExtensionFee());
    assertEquals(LocalDate.parse("2026-12-28"), r1.getEndDate());
    verify(extensionLogRepository).save(any(ExtensionLog.class));

    Device lens = makeDevice(6L, DeviceCategory.LENS, 100_000, 400_000);
    Rental r7 = makeRental(7L, lens, "2026-12-18", "2026-12-23", 600_000, RentalStatus.PICKED_UP);
    Rental r8 = makeRental(8L, lens, "2026-12-24", "2026-12-25", 200_000, RentalStatus.RESERVED);
    when(rentalRepository.findById(7L)).thenReturn(Optional.of(r7));
    when(rentalRepository.findByDeviceIdAndStatusIn(6L, List.of(RentalStatus.RESERVED, RentalStatus.PICKED_UP)))
        .thenReturn(List.of(r7, r8));

    ExtendRentalRequest conflictReq = new ExtendRentalRequest();
    conflictReq.setNewEndDate("2026-12-24");
    ApiException conflict = assertThrows(ApiException.class, () -> service.extendRental(7L, conflictReq));
    assertEquals(HttpStatus.CONFLICT, conflict.getStatus());
  }

  @Test
  void extendRentalRejectsMaxExtensionsOverdueAndBadDates() {
    Device cam = makeDevice(3L, DeviceCategory.CAMERA, 250_000, 800_000);
    Rental maxExt = makeRental(9L, cam, "2026-12-26", "2026-12-29", 500_000, RentalStatus.RESERVED);
    maxExt.setExtensionCount(2);
    Rental overdue = makeRental(10L, cam, "2026-12-16", "2026-12-19", 1_000_000, RentalStatus.PICKED_UP);
    when(rentalRepository.findById(9L)).thenReturn(Optional.of(maxExt));
    when(rentalRepository.findById(10L)).thenReturn(Optional.of(overdue));

    ExtendRentalRequest req = new ExtendRentalRequest();
    req.setNewEndDate("2026-12-30");
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.extendRental(9L, req)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> service.extendRental(10L, req)).getStatus());
  }

  @Test
  void returnRentalHandlesLateCapDamageAndEarlyReturn() throws Exception {
    Device d2 = makeDevice(2L, DeviceCategory.CAMERA, 350_000, 1_200_000);
    Rental r11 = makeRental(11L, d2, "2026-12-12", "2026-12-16", 1_750_000, RentalStatus.PICKED_UP);
    when(rentalRepository.findById(11L)).thenReturn(Optional.of(r11));
    when(rentalRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    ReturnRentalRequest zeroDamage = mapper.readValue("{\"damageFee\":0}", ReturnRentalRequest.class);
    Rental returned11 = service.returnRental(11L, zeroDamage);
    assertEquals(1_200_000, returned11.getLateFee());
    assertEquals(0, returned11.getRefundAmount());
    assertEquals(0, returned11.getExtraCharge());
    assertEquals(RentalStatus.RETURNED, returned11.getStatus());

    Device d6 = makeDevice(6L, DeviceCategory.LENS, 100_000, 400_000);
    Rental early = makeRental(7L, d6, "2026-12-18", "2026-12-23", 600_000, RentalStatus.PICKED_UP);
    when(rentalRepository.findById(7L)).thenReturn(Optional.of(early));
    Rental returned7 = service.returnRental(7L, null);
    assertEquals(600_000, returned7.getRentalFee());
    assertEquals(0, returned7.getLateFee());
    assertEquals(400_000, returned7.getRefundAmount());

    ReturnRentalRequest decimalDamage = mapper.readValue("{\"damageFee\":12.5}", ReturnRentalRequest.class);
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> service.returnRental(7L, decimalDamage)).getStatus());
  }

  @Test
  void returnReportAvoidsDivisionByZeroAndOverflow() {
    Device d1 = makeDevice(1L, DeviceCategory.CAMERA, 300_000, 1_000_000);
    Rental big1 = makeRental(100L, d1, "2026-12-01", "2026-12-10", 1_500_000_000, RentalStatus.RETURNED);
    big1.setReturnedDate(LocalDate.parse("2026-12-10"));
    Rental big2 = makeRental(101L, d1, "2026-12-05", "2026-12-12", 1_500_000_000, RentalStatus.RETURNED);
    big2.setReturnedDate(LocalDate.parse("2026-12-14"));

    when(rentalRepository.findAllByOrderByIdAsc()).thenReturn(List.of(big1, big2));
    Map<String, Object> report = service.getReturnReport("2026-12-01", "2026-12-21");
    assertEquals(2, report.get("returnedCount"));
    assertEquals(1, report.get("lateCount"));
    assertEquals(50, report.get("lateRate"));
    assertEquals(3_000_000_000L, report.get("totalRevenue"));

    Map<String, Object> emptyReport = service.getReturnReport("2026-11-01", "2026-11-10");
    assertEquals(0, emptyReport.get("returnedCount"));
    assertEquals(0, emptyReport.get("lateRate"));
    assertEquals(0L, emptyReport.get("totalRevenue"));
  }
}
