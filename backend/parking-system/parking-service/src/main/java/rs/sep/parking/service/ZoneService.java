package rs.sep.parking.service;

import jakarta.persistence.criteria.*;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.ConversionException;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.ClassUtils;
import rs.sep.parking.common.components.PriceCalculator;
import rs.sep.parking.common.components.ZoneRuleValidator;
import rs.sep.parking.dto.PriceQuote;
import rs.sep.parking.dto.SearchCriterion;
import rs.sep.parking.dto.ZoneResponse;
import rs.sep.parking.exceptions.InvalidSearchException;
import rs.sep.parking.exceptions.NotFoundException;
import rs.sep.parking.exceptions.RuleViolationException;
import rs.sep.parking.model.ParkingSession;
import rs.sep.parking.model.Zone;
import rs.sep.parking.repositories.ZoneRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

@Service
@RequiredArgsConstructor
public class ZoneService {

    public static final String FREE_PERIOD = "FREE_PERIOD";

    private final ZoneRepository zoneRepository;
    private final ZoneRuleValidator zoneRuleValidator;
    private final PriceCalculator priceCalculator;

    private static final Map<String, BiFunction<Root<Zone>, CriteriaQuery<?>, Path<?>>> SEARCHABLE_FIELDS = Map.ofEntries(
            Map.entry("code", (zone, query) -> zone.get("code")),
            Map.entry("name", (zone, query) -> zone.get("name")),
            Map.entry("location", (zone, query) -> zone.get("location")),
            Map.entry("currency", (zone, query) -> zone.get("currency")),
            Map.entry("minParkingMinutes", (zone, query) -> rule(zone).get("minParkingMinutes")),
            Map.entry("maxParkingMinutes", (zone, query) -> rule(zone).get("maxParkingMinutes")),
            Map.entry("extensionsAllowed", (zone, query) -> rule(zone).get("extensionsAllowed")),
            Map.entry("maxExtensionCount", (zone, query) -> rule(zone).get("maxExtensionCount")),
            Map.entry("maxMinutesPerExtension", (zone, query) -> rule(zone).get("maxMinutesPerExtension")),
            Map.entry("pricePerHour", (zone, query) -> {
                query.distinct(true);                       // matches if ANY tariff matches; no duplicate zones
                return zone.join("tariffs").get("pricePerHour");
            }));

    @SuppressWarnings("unchecked")
    private static Join<Zone, ?> rule(Root<Zone> zone) {
        return zone.getJoins().stream()
                .filter(join -> join.getAttribute().getName().equals("rule"))
                .findFirst()
                .map(join -> (Join<Zone, ?>) join)
                .orElseGet(() -> zone.join("rule"));
    }

    public List<ZoneResponse> search(List<SearchCriterion> criteria) {
        List<Specification<Zone>> conditions = criteria.stream().map(this::toSpecification).toList();
        Specification<Zone> spec = Specification.allOf(conditions).and((zone, q, cb) -> cb.isTrue(zone.get("active")));
        return zoneRepository.findAll(spec, Sort.by("code")).stream().map(ZoneResponse::from).toList();
    }

    public PriceQuote quote(UUID zoneId, int durationMinutes, Instant start) {
        Zone zone = zoneRepository.findWithDetailsById(zoneId)
                .orElseThrow(() -> new NotFoundException("Zone"));
        zoneRuleValidator.validateNewSession(zone, durationMinutes);

        return priced(zone, start, durationMinutes);
    }

    /** The added time begins where the paid time ends, so it is priced from there and not from {@code now}. */
    public PriceQuote quoteExtension(ParkingSession session, int additionalMinutes, Instant now) {
        Zone zone = zoneRepository.findWithDetailsById(session.getZone().getId())
                .orElseThrow(() -> new NotFoundException("Zone"));
        zoneRuleValidator.validateExtension(session, zone, additionalMinutes, now);

        return priced(zone, session.getEndAt(), additionalMinutes);
    }

    private PriceQuote priced(Zone zone, Instant start, int durationMinutes) {
        BigDecimal amount = priceCalculator.price(zone, start, durationMinutes);
        if (amount.signum() == 0) {
            throw new RuleViolationException(FREE_PERIOD,
                    "Parking in the zone " + zone.getCode() + " is free during this period.");
        }
        return new PriceQuote(zone.getId(), durationMinutes, amount, zone.getCurrency(),
                start, start.plus(durationMinutes, ChronoUnit.MINUTES));
    }

    private Specification<Zone> toSpecification(SearchCriterion criterion) {
        if (criterion == null) {
            throw new InvalidSearchException("search condition is missing");
        }
        if (SEARCHABLE_FIELDS.get(criterion.field()) == null) {
            throw new InvalidSearchException(criterion.field(), "unknown field");
        }

        return (zone, query, criterionBuilder) -> predicate(criterionBuilder, SEARCHABLE_FIELDS.get(criterion.field()).apply(zone, query), criterion);
    }

    private static Predicate predicate(CriteriaBuilder criteriaBuilder, Path path, SearchCriterion criterion) {

        Class<?> type = ClassUtils.resolvePrimitiveIfNecessary(path.getJavaType());
        String field = criterion.field();

        return switch (criterion.operator()) {
            case EQUALS -> criteriaBuilder.equal(path, convert(criterion.value(), type, field));
            case NOT_EQUALS -> criteriaBuilder.notEqual(path, convert(criterion.value(), type, field));
            case IN -> path.in(Arrays.stream(criterion.value().split(","))
                    .map(String::strip)
                    .map(value -> convert(value, type, field))
                    .toList());
            case CONTAINS -> {
                requireType(type == String.class, field, "CONTAINS works only on text fields");
                yield criteriaBuilder.like(criteriaBuilder.lower(path), "%" + criterion.value().toLowerCase(Locale.ROOT) + "%");
            }
            case GREATER_THAN, GREATER_THAN_OR_EQUAL, LESS_THAN, LESS_THAN_OR_EQUAL -> {
                requireType(Number.class.isAssignableFrom(type), field,
                        criterion.operator() + " works only on number fields");
                Comparable value = (Comparable) convert(criterion.value(), type, field);
                yield switch (criterion.operator()) {
                    case GREATER_THAN -> criteriaBuilder.greaterThan(path, value);
                    case GREATER_THAN_OR_EQUAL -> criteriaBuilder.greaterThanOrEqualTo(path, value);
                    case LESS_THAN -> criteriaBuilder.lessThan(path, value);
                    default -> criteriaBuilder.lessThanOrEqualTo(path, value);
                };
            }
        };
    }

    private static void requireType(boolean ok, String field, String message) {
        if (!ok) {
            throw new InvalidSearchException(field, message);
        }
    }

    private static Object convert(String value, Class<?> type, String field) {
        try {
            Object converted = DefaultConversionService.getSharedInstance().convert(value.strip(), type);
            if (converted == null) {
                throw new InvalidSearchException(field, "value is required");
            }
            return converted;
        } catch(ConversionException e) {
            throw new InvalidSearchException(field, "'" + value + "' is not a valid " + type.getSimpleName());
        }
    }

}
