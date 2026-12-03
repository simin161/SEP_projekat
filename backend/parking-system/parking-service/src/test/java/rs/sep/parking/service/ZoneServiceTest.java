package rs.sep.parking.service;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.metamodel.Attribute;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import rs.sep.parking.common.components.PriceCalculator;
import rs.sep.parking.common.components.ZoneRuleValidator;
import rs.sep.parking.dto.SearchCriterion;
import rs.sep.parking.dto.ZoneResponse;
import rs.sep.parking.exceptions.InvalidSearchException;
import rs.sep.parking.model.Tariff;
import rs.sep.parking.model.Zone;
import rs.sep.parking.model.ZoneRule;
import rs.sep.parking.model.enums.SearchOperator;
import rs.sep.parking.repositories.ZoneRepository;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ZoneServiceTest {

    @Mock
    ZoneRepository zoneRepository;

    @Mock
    Root<Zone> root;

    @Mock
    CriteriaQuery<?> query;

    @Mock
    CriteriaBuilder cb;

    @Mock
    Path<Boolean> activePath;

    @Mock
    ZoneRuleValidator zoneRuleValidator;

    @Mock
    PriceCalculator priceCalculator;

    ZoneService service;

    @BeforeEach
    void setUp() {
        service = new ZoneService(zoneRepository, zoneRuleValidator, priceCalculator);
    }

    // --- loading and mapping ---

    @Test
    void noCriteriaLoadsActiveZonesSortedByCode() {
        given(zoneRepository.findAll(any(Specification.class), any(Sort.class))).willReturn(List.of(zoneZ1()));

        List<ZoneResponse> result = service.search(List.of());

        verify(zoneRepository).findAll(any(Specification.class), eq(Sort.by("code")));
        // The only condition is "active = true".
        toPredicate(capturedSpec());
        verify(cb).isTrue(activePath);

        assertThat(result).singleElement().satisfies(zone -> {
            assertThat(zone.code()).isEqualTo("Z1");
            assertThat(zone.currency()).isEqualTo("RSD");
            assertThat(zone.rule().minParkingMinutes()).isEqualTo(15);
            assertThat(zone.rule().maxParkingMinutes()).isEqualTo(60);
            assertThat(zone.rule().extensionsAllowed()).isFalse();
            assertThat(zone.tariffs()).singleElement()
                    .satisfies(t -> assertThat(t.pricePerHour()).isEqualByComparingTo("120.00"));
        });
    }

    @Test
    void unknownFieldIsRejectedBeforeQuerying() {
        assertThatThrownBy(() -> service.search(List.of(criterion("curency", SearchOperator.EQUALS, "EUR"))))
                .isInstanceOf(InvalidSearchException.class)
                .hasMessageContaining("curency");

        verifyNoInteractions(zoneRepository);
    }

    // --- operators and value conversion ---

    @Test
    void equalsOnTextField() {
        Path<Object> currency = pathOfType(String.class);
        doReturn(currency).when(root).get("currency");

        searchAndBuild(criterion("currency", SearchOperator.EQUALS, "EUR"));

        verify(cb).equal(currency, "EUR");
    }

    @Test
    void notEqualsOnTextField() {
        Path<Object> code = pathOfType(String.class);
        doReturn(code).when(root).get("code");

        searchAndBuild(criterion("code", SearchOperator.NOT_EQUALS, "Z1"));

        verify(cb).notEqual(code, "Z1");
    }

    @Test
    void ruleFieldIsReachedThroughJoinAndValueConvertedToNumber() {
        Join<Zone, ZoneRule> rule = ruleJoin();
        Path<Object> maxParking = pathOfType(int.class);
        doReturn(maxParking).when(rule).get("maxParkingMinutes");

        searchAndBuild(criterion("maxParkingMinutes", SearchOperator.GREATER_THAN_OR_EQUAL, "120"));

        verify(cb).greaterThanOrEqualTo(any(Expression.class), eq(120));
    }

    @Test
    void eachComparisonOperatorMapsToItsCriteriaMethod() {
        Join<Zone, ZoneRule> rule = ruleJoin();
        Path<Object> minParking = pathOfType(int.class);
        doReturn(minParking).when(rule).get("minParkingMinutes");

        searchAndBuild(
                criterion("minParkingMinutes", SearchOperator.GREATER_THAN, "10"),
                criterion("minParkingMinutes", SearchOperator.LESS_THAN, "60"),
                criterion("minParkingMinutes", SearchOperator.LESS_THAN_OR_EQUAL, "30"));

        verify(cb).greaterThan(any(Expression.class), eq(10));
        verify(cb).lessThan(any(Expression.class), eq(60));
        verify(cb).lessThanOrEqualTo(any(Expression.class), eq(30));
    }

    @Test
    void booleanValueIsConverted() {
        Join<Zone, ZoneRule> rule = ruleJoin();
        Path<Object> extensions = pathOfType(boolean.class);
        doReturn(extensions).when(rule).get("extensionsAllowed");

        searchAndBuild(criterion("extensionsAllowed", SearchOperator.EQUALS, "true"));

        verify(cb).equal(extensions, true);
    }

    @Test
    void containsIsCaseInsensitiveSubstringMatch() {
        Path<Object> name = pathOfType(String.class);
        doReturn(name).when(root).get("name");
        Expression<String> lowerName = mock();
        doReturn(lowerName).when(cb).lower(any());

        searchAndBuild(criterion("name", SearchOperator.CONTAINS, "ZONA"));

        verify(cb).like(lowerName, "%zona%");
    }

    @Test
    void inSplitsTrimsAndConvertsEachValue() {
        Path<Object> code = pathOfType(String.class);
        doReturn(code).when(root).get("code");

        searchAndBuild(criterion("code", SearchOperator.IN, "Z1, A1"));

        verify(code).in(List.of("Z1", "A1"));
    }

    @Test
    void priceFilterJoinsTariffsWithoutDuplicateZones() {
        Join<Zone, Tariff> tariffs = mock();
        doReturn(tariffs).when(root).join("tariffs");
        Path<Object> price = pathOfType(BigDecimal.class);
        doReturn(price).when(tariffs).get("pricePerHour");

        searchAndBuild(criterion("pricePerHour", SearchOperator.LESS_THAN_OR_EQUAL, "50"));

        verify(query).distinct(true);
        verify(cb).lessThanOrEqualTo(any(Expression.class), eq(new BigDecimal("50")));
    }

    @Test
    void twoRuleConditionsReuseOneJoin() {
        Join<Zone, ZoneRule> rule = mock();
        Attribute<Zone, ?> ruleAttribute = mock();
        given(ruleAttribute.getName()).willReturn("rule");
        doReturn(ruleAttribute).when(rule).getAttribute();
        doReturn(Set.of(rule)).when(root).getJoins();
        doReturn(pathOfType(int.class)).when(rule).get("minParkingMinutes");
        doReturn(pathOfType(int.class)).when(rule).get("maxParkingMinutes");

        searchAndBuild(
                criterion("minParkingMinutes", SearchOperator.GREATER_THAN_OR_EQUAL, "30"),
                criterion("maxParkingMinutes", SearchOperator.LESS_THAN_OR_EQUAL, "120"));

        verify(root, never()).join("rule");
    }

    // --- invalid values and operator/type mismatches → InvalidSearchException (400) ---

    @Test
    void textForNumberFieldIsRejected() {
        Join<Zone, ZoneRule> rule = ruleJoin();
        doReturn(pathOfType(int.class)).when(rule).get("maxParkingMinutes");

        Specification<Zone> spec = search(criterion("maxParkingMinutes", SearchOperator.GREATER_THAN, "abc"));

        assertThatThrownBy(() -> toPredicate(spec))
                .isInstanceOf(InvalidSearchException.class)
                .hasMessageContaining("abc");
    }

    @Test
    void emptyValueForNumberFieldIsRejected() {
        Join<Zone, ZoneRule> rule = ruleJoin();
        doReturn(pathOfType(int.class)).when(rule).get("minParkingMinutes");

        Specification<Zone> spec = search(criterion("minParkingMinutes", SearchOperator.EQUALS, ""));

        assertThatThrownBy(() -> toPredicate(spec))
                .isInstanceOf(InvalidSearchException.class)
                .hasMessageContaining("required");
    }

    @Test
    void comparisonOnTextFieldIsRejected() {
        doReturn(pathOfType(String.class)).when(root).get("name");

        Specification<Zone> spec = search(criterion("name", SearchOperator.GREATER_THAN, "A"));

        assertThatThrownBy(() -> toPredicate(spec)).isInstanceOf(InvalidSearchException.class);
    }

    @Test
    void comparisonOnBooleanFieldIsRejected() {
        Join<Zone, ZoneRule> rule = ruleJoin();
        doReturn(pathOfType(boolean.class)).when(rule).get("extensionsAllowed");

        Specification<Zone> spec = search(criterion("extensionsAllowed", SearchOperator.GREATER_THAN, "false"));

        assertThatThrownBy(() -> toPredicate(spec)).isInstanceOf(InvalidSearchException.class);
    }

    @Test
    void containsOnNumberFieldIsRejected() {
        Join<Zone, ZoneRule> rule = ruleJoin();
        doReturn(pathOfType(int.class)).when(rule).get("minParkingMinutes");

        Specification<Zone> spec = search(criterion("minParkingMinutes", SearchOperator.CONTAINS, "1"));

        assertThatThrownBy(() -> toPredicate(spec)).isInstanceOf(InvalidSearchException.class);
    }

    // --- helpers ---

    /** Runs the search, then builds the query the way the repository would. */
    private void searchAndBuild(SearchCriterion... criteria) {
        toPredicate(search(criteria));
    }

    private Specification<Zone> search(SearchCriterion... criteria) {
        given(zoneRepository.findAll(any(Specification.class), any(Sort.class))).willReturn(List.of());
        service.search(List.of(criteria));
        return capturedSpec();
    }

    @SuppressWarnings("unchecked")
    private Specification<Zone> capturedSpec() {
        ArgumentCaptor<Specification<Zone>> spec = ArgumentCaptor.forClass(Specification.class);
        verify(zoneRepository).findAll(spec.capture(), any(Sort.class));
        return spec.getValue();
    }

    private void toPredicate(Specification<Zone> spec) {
        // Lenient: when a condition is rejected, building stops before "active" is reached.
        lenient().doReturn(activePath).when(root).get("active");
        spec.toPredicate(root, query, cb);
    }

    private Join<Zone, ZoneRule> ruleJoin() {
        Join<Zone, ZoneRule> rule = mock();
        doReturn(rule).when(root).join("rule");
        return rule;
    }

    private static Path<Object> pathOfType(Class<?> javaType) {
        Path<Object> path = mock();
        doReturn(javaType).when(path).getJavaType();
        return path;
    }

    private static SearchCriterion criterion(String field, SearchOperator operator, String value) {
        return new SearchCriterion(field, operator, value);
    }

    private static Zone zoneZ1() {
        ZoneRule rule = ZoneRule.builder()
                .minParkingMinutes(15).maxParkingMinutes(60).parkingStepMinutes(15)
                .extensionsAllowed(false).maxExtensionCount(0).maxMinutesPerExtension(0)
                .build();
        Tariff tariff = Tariff.builder()
                .timeFrom(LocalTime.of(7, 0)).timeTo(LocalTime.of(21, 0)).pricePerHour(new BigDecimal("120.00"))
                .build();
        return Zone.builder()
                .code("Z1").name("Ekstra zona – Centar").location("Centar, Novi Sad").currency("RSD")
                .rule(rule).tariffs(List.of(tariff))
                .build();
    }
}
