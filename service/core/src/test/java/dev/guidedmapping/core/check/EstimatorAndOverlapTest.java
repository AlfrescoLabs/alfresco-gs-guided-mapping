package dev.guidedmapping.core.check;

import static org.assertj.core.api.Assertions.assertThat;

import dev.guidedmapping.core.model.Source;
import dev.guidedmapping.core.testing.FixtureSchemas;
import org.junit.jupiter.api.Test;

class EstimatorAndOverlapTest {

    private final OverlapDetector detector = new OverlapDetector(new SchemaIndex(FixtureSchemas.seed()));

    @Test
    void weightsChangeTheEstimate() {
        assertThat(Estimator.estimate(1, 2, 1000)).isEqualTo(500);
        assertThat(Estimator.estimate(3, 4, 1000)).isEqualTo(750);
        assertThat(Estimator.estimate(0, 4, 1000)).isZero();
        assertThat(Estimator.estimate(1, 0, 1000)).isZero();
        assertThat(Estimator.estimate(87, 100, 761_394_284L)).isEqualTo(662_413_027L);
    }

    @Test
    void sharePercentIsRoundedDown() {
        assertThat(Estimator.sharePercent(96, 1000)).isEqualTo(9);
        assertThat(Estimator.sharePercent(1, 0)).isZero();
    }

    @Test
    void containmentAndOverlap() {
        Source legal = new Source.LocationSource("/Sites/legal/documentLibrary", true);
        Source contracts = new Source.LocationSource(FixtureSchemas.CONTRACTS, true);
        assertThat(detector.covers(legal, contracts)).isTrue();
        assertThat(detector.covers(contracts, legal)).isFalse();
        assertThat(detector.structural(contracts, legal)).isTrue();
        assertThat(detector.covers(new Source.TypeSource("cm:content"), new Source.TypeSource("acme:contract")))
                .isTrue();
        assertThat(detector.covers(new Source.CategorySource("HR"), new Source.CategorySource("hr/Personnel")))
                .isTrue();
        assertThat(detector.covers(new Source.TagSource("a"), new Source.TagSource("A")))
                .isTrue();
        assertThat(detector.covers(
                        new Source.PropertySource("cm:author", "Ana"), new Source.PropertySource("cm:author", " ana ")))
                .isTrue();
        assertThat(detector.structural(contracts, new Source.TagSource("signed")))
                .isFalse();
        assertThat(OverlapDetector.sameKind(contracts, legal)).isTrue();
    }
}
