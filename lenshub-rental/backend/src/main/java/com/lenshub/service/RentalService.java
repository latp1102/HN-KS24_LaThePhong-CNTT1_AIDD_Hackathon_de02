package com.lenshub.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.lenshub.dto.CreateRentalRequest;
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
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RentalService {
  public static final int MAX_RENTAL_DAYS = 14;
  public static final int MAX_EXTENSION_COUNT = 2;
  public static final int MAX_ADDED_DAYS = 7;
  public static final int FULL_PRICE_ADDED_DAYS = 3;
  public static final int HALF_RATE_LATE_DAYS = 2;
  private static final BigDecimal EXTENSION_DISCOUNT_RATE = new BigDecimal("0.8");
  private static final BigDecimal EARLY_LATE_RATE = new BigDecimal("0.5");
  private static final List<RentalStatus> ACTIVE_STATUSES = List.of(RentalStatus.RESERVED, RentalStatus.PICKED_UP);

  private final RentalRepository rentalRepository;
  private final DeviceRepository deviceRepository;
  private final ExtensionLogRepository extensionLogRepository;
  private final String configuredToday;

  public RentalService(
      RentalRepository rentalRepository,
      DeviceRepository deviceRepository,
      ExtensionLogRepository extensionLogRepository,
      @Value("${lenshub.today:2026-12-21}") String configuredToday) {
    this.rentalRepository = rentalRepository;
    this.deviceRepository = deviceRepository;
    this.extensionLogRepository = extensionLogRepository;
    this.configuredToday = configuredToday;
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  /** Both periods include their first and last day. */
  public static boolean periodsOverlap(LocalDate startA, LocalDate endA, LocalDate startB, LocalDate endB) {
    return !startA.isAfter(endB) && !startB.isAfter(endA);
  }

  public List<Device> listDevices() {
    return deviceRepository.findAllByOrderByIdAsc();
  }

  public List<Rental> listRentals(String statusFilter, String categoryFilter, String dateFilter) {
    RentalStatus status = null;
    if (statusFilter != null && !statusFilter.isEmpty()) {
      try {
        status = RentalStatus.valueOf(statusFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid status filter");
      }
    }
    DeviceCategory category = null;
    if (categoryFilter != null && !categoryFilter.isEmpty()) {
      try {
        category = DeviceCategory.valueOf(categoryFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid category filter");
      }
    }
    LocalDate date = null;
    if (dateFilter != null && !dateFilter.isEmpty()) {
      date = parseStrictDate(dateFilter, "date");
    }

    List<Rental> rentals = rentalRepository.findAllByOrderByIdAsc();
    if (status != null) {
      final RentalStatus targetStatus = status;
      rentals = rentals.stream().filter(r -> r.getStatus() == targetStatus).toList();
    }
    if (category != null) {
      final DeviceCategory targetCategory = category;
      rentals = rentals.stream().filter(r -> r.getDevice().getCategory() == targetCategory).toList();
    }
    if (date != null) {
      final LocalDate targetDate = date;
      rentals = rentals.stream()
          .filter(r -> !r.getStartDate().isAfter(targetDate) && !r.getEndDate().isBefore(targetDate))
          .toList();
    }
    return rentals;
  }

  private Rental findRental(Long rentalId) {
    return rentalRepository.findById(rentalId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Rental not found"));
  }

  public Map<String, Object> getRentalDetail(Long rentalId) {
    Rental rental = findRental(rentalId);
    List<ExtensionLog> history = extensionLogRepository.findByRentalIdOrderByIdAsc(rentalId);
    return Map.of("rental", rental, "history", history);
  }

  private boolean hasConflict(Long deviceId, Long ignoredRentalId, LocalDate start, LocalDate end) {
    return rentalRepository.findByDeviceIdAndStatusIn(deviceId, ACTIVE_STATUSES).stream()
        .filter(other -> ignoredRentalId == null || !other.getId().equals(ignoredRentalId))
        .anyMatch(other -> periodsOverlap(start, end, other.getStartDate(), other.getEndDate()));
  }

  public Rental createRental(CreateRentalRequest request) {
    if (request == null || request.getCustomerName() == null || request.getCustomerName().isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "customerName is required");
    }
    if (request.getDeviceId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "deviceId is required");
    }
    Device device = deviceRepository.findById(request.getDeviceId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Device not found"));
    LocalDate startDate = parseStrictDate(request.getStartDate(), "startDate");
    LocalDate endDate = parseStrictDate(request.getEndDate(), "endDate");
    if (startDate.isBefore(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "startDate cannot be in the past");
    }
    if (endDate.isBefore(startDate)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "endDate cannot be before startDate");
    }
    long days = ChronoUnit.DAYS.between(startDate, endDate) + 1;
    if (days > MAX_RENTAL_DAYS) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "A rental lasts at most 14 days");
    }
    if (hasConflict(device.getId(), null, startDate, endDate)) {
      throw new ApiException(HttpStatus.CONFLICT, "Device is already rented in this period");
    }

    Rental rental = new Rental();
    rental.setDevice(device);
    rental.setCustomerName(request.getCustomerName().trim());
    rental.setStartDate(startDate);
    rental.setEndDate(endDate);
    rental.setRentalFee((int) days * device.getDailyRate());
    rental.setDeposit(device.getDeposit());
    rental.setStatus(RentalStatus.RESERVED);
    return rentalRepository.save(rental);
  }

  public Rental pickUpRental(Long rentalId) {
    Rental rental = findRental(rentalId);
    if (rental.getStatus() != RentalStatus.RESERVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only RESERVED rentals can be picked up");
    }
    LocalDate today = getToday();
    if (today.isBefore(rental.getStartDate()) || today.isAfter(rental.getEndDate())) {
      throw new ApiException(HttpStatus.CONFLICT, "Pick-up is only allowed during the rental period");
    }
    rental.setStatus(RentalStatus.PICKED_UP);
    return rentalRepository.save(rental);
  }

  @Transactional
  public Map<String, Object> extendRental(Long rentalId, ExtendRentalRequest request) {
    Rental rental = findRental(rentalId);
    String rawNewEndDate = request != null ? request.getNewEndDate() : null;
    LocalDate newEndDate = parseStrictDate(rawNewEndDate, "newEndDate");

    if (rental.getStatus() != RentalStatus.RESERVED && rental.getStatus() != RentalStatus.PICKED_UP) {
      throw new ApiException(HttpStatus.CONFLICT, "Only RESERVED or PICKED_UP rentals can be extended");
    }
    LocalDate today = getToday();
    LocalDate oldEndDate = rental.getEndDate();
    if (oldEndDate.isBefore(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "Rental is overdue; return it instead of extending");
    }
    if (rental.getExtensionCount() >= MAX_EXTENSION_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT, "Maximum extension limit (2) reached");
    }
    if (!newEndDate.isAfter(oldEndDate)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newEndDate must be after the current endDate");
    }
    long addedDaysLong = ChronoUnit.DAYS.between(oldEndDate, newEndDate);
    if (addedDaysLong > MAX_ADDED_DAYS) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "One extension adds at most 7 days");
    }
    int addedDays = (int) addedDaysLong;

    if (hasConflict(rental.getDevice().getId(), rental.getId(), oldEndDate.plusDays(1), newEndDate)) {
      throw new ApiException(HttpStatus.CONFLICT, "Device is booked by another rental in the extra days");
    }

    int fullDays = Math.min(addedDays, FULL_PRICE_ADDED_DAYS);
    int discountedDays = Math.max(0, addedDays - FULL_PRICE_ADDED_DAYS);
    BigDecimal dailyRate = BigDecimal.valueOf(rental.getDevice().getDailyRate());
    BigDecimal fullFee = dailyRate.multiply(BigDecimal.valueOf(fullDays));
    BigDecimal discountedFee = dailyRate
        .multiply(BigDecimal.valueOf(discountedDays))
        .multiply(EXTENSION_DISCOUNT_RATE)
        .setScale(0, RoundingMode.HALF_UP);
    long feeLong = fullFee.add(discountedFee).longValueExact();
    long totalExtensionFee = (long) rental.getExtensionFee() + feeLong;
    if (feeLong > Integer.MAX_VALUE || totalExtensionFee > Integer.MAX_VALUE) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Calculated extension fee exceeds integer limit");
    }
    int fee = (int) feeLong;

    rental.setEndDate(newEndDate);
    rental.setExtensionCount(rental.getExtensionCount() + 1);
    rental.setExtensionFee((int) totalExtensionFee);
    Rental saved = rentalRepository.save(rental);

    ExtensionLog log = new ExtensionLog();
    log.setRentalId(rentalId);
    log.setOldEndDate(oldEndDate);
    log.setNewEndDate(newEndDate);
    log.setAddedDays(addedDays);
    log.setFee(fee);
    log.setCreatedAt(today);
    extensionLogRepository.save(log);

    List<ExtensionLog> history = extensionLogRepository.findByRentalIdOrderByIdAsc(rentalId);
    return Map.of("rental", saved, "fee", fee, "history", history);
  }

  private int parseDamageFee(ReturnRentalRequest request) {
    if (request == null || request.getDamageFee() == null || request.getDamageFee().isNull()) {
      return 0;
    }
    JsonNode node = request.getDamageFee();
    if (node.isTextual()) {
      String text = node.asText().trim();
      if (text.isEmpty()) {
        return 0;
      }
      if (!text.matches("^\\d+$")) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "damageFee must be a non-negative integer");
      }
      try {
        long value = Long.parseLong(text);
        if (value > Integer.MAX_VALUE) {
          throw new ApiException(HttpStatus.BAD_REQUEST, "damageFee exceeds integer limit");
        }
        return (int) value;
      } catch (NumberFormatException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "damageFee exceeds integer limit");
      }
    }
    if (node.isNumber()) {
      if (!node.isIntegralNumber()) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "damageFee must be a non-negative integer");
      }
      BigInteger value = node.bigIntegerValue();
      if (value.signum() < 0 || value.compareTo(BigInteger.valueOf(Integer.MAX_VALUE)) > 0) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "damageFee must be between 0 and " + Integer.MAX_VALUE);
      }
      return value.intValue();
    }
    throw new ApiException(HttpStatus.BAD_REQUEST, "damageFee must be a non-negative integer");
  }

  @Transactional
  public Rental returnRental(Long rentalId, ReturnRentalRequest request) {
    int damageFee = parseDamageFee(request);
    Rental rental = findRental(rentalId);
    if (rental.getStatus() != RentalStatus.PICKED_UP) {
      throw new ApiException(HttpStatus.CONFLICT, "Only PICKED_UP rentals can be returned");
    }

    LocalDate today = getToday();
    long lateDays = Math.max(0L, ChronoUnit.DAYS.between(rental.getEndDate(), today));
    int lateFee = 0;
    if (lateDays > 0) {
      long firstTwoDays = Math.min(lateDays, HALF_RATE_LATE_DAYS);
      long extraLateDays = Math.max(0L, lateDays - HALF_RATE_LATE_DAYS);
      BigDecimal dailyRate = BigDecimal.valueOf(rental.getDevice().getDailyRate());
      BigDecimal halfRateFee = dailyRate
          .multiply(BigDecimal.valueOf(firstTwoDays))
          .multiply(EARLY_LATE_RATE)
          .setScale(0, RoundingMode.HALF_UP);
      BigDecimal fullRateFee = dailyRate.multiply(BigDecimal.valueOf(extraLateDays));
      BigDecimal rawLateFee = halfRateFee.add(fullRateFee);
      lateFee = rawLateFee.min(BigDecimal.valueOf(rental.getDeposit())).intValueExact();
    }

    long deposit = rental.getDeposit();
    long totalCharge = (long) lateFee + (long) damageFee;
    long refundLong = Math.max(deposit - totalCharge, 0L);
    long extraLong = Math.max(totalCharge - deposit, 0L);
    if (refundLong > Integer.MAX_VALUE || extraLong > Integer.MAX_VALUE) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Settlement amount exceeds integer limit");
    }

    rental.setLateFee(lateFee);
    rental.setDamageFee(damageFee);
    rental.setRefundAmount((int) refundLong);
    rental.setExtraCharge((int) extraLong);
    rental.setStatus(RentalStatus.RETURNED);
    rental.setReturnedDate(today);
    return rentalRepository.save(rental);
  }

  public Map<String, Object> getReturnReport(String rawFrom, String rawTo) {
    LocalDate fromDate = parseStrictDate(rawFrom, "from");
    LocalDate toDate = parseStrictDate(rawTo, "to");
    if (fromDate.isAfter(toDate)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "from must not be after to");
    }

    List<Rental> returnedRentals = rentalRepository.findAllByOrderByIdAsc().stream()
        .filter(r -> r.getStatus() == RentalStatus.RETURNED && r.getReturnedDate() != null)
        .filter(r -> !r.getReturnedDate().isBefore(fromDate) && !r.getReturnedDate().isAfter(toDate))
        .toList();

    int returnedCount = returnedRentals.size();
    int lateCount = (int) returnedRentals.stream()
        .filter(r -> r.getReturnedDate().isAfter(r.getEndDate()))
        .count();
    int lateRate = returnedCount == 0
        ? 0
        : BigDecimal.valueOf(lateCount)
            .multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(returnedCount), 0, RoundingMode.HALF_UP)
            .intValueExact();

    long totalRevenue = 0L;
    for (Rental rental : returnedRentals) {
      totalRevenue += (long) rental.getRentalFee()
          + (long) rental.getExtensionFee()
          + (long) rental.getLateFee()
          + (long) rental.getDamageFee();
    }

    return Map.of(
        "from", fromDate.toString(),
        "to", toDate.toString(),
        "returnedCount", returnedCount,
        "lateCount", lateCount,
        "lateRate", lateRate,
        "totalRevenue", totalRevenue);
  }
}
