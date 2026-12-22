package de.windenshelter.flugbuch.model;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;



/**
 * A confirmed volunteer helper (tickets #54, #66). One person = one row,
 * identified by email; the days per event live in {@link HelperAvailability}. Rows only ever land here through {@code HelperService#confirm},
 * which applies a {@link HelperConfirmationToken} once its email link has
 * been clicked - there is no direct, unconfirmed write path into this table,
 * so every row here is a real, mail-verified helper.
 */
@Entity
@Table(name = "helpers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Helper {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String firstName;

    @Column(nullable = false)
    private String lastName;

    @Column(nullable = false)
    private String phone;

    /**
     * The helper's identity for the create-vs-update decision: submitting
     * the registration form again with an already-known email updates this
     * row instead of creating a second one. See {@code HelperService}.
     */
    @Column(unique = true, nullable = false)
    private String email;

    /**
     * Free-text list of skills (e.g. "winch driver, retrieval, radio"), not
     * a fixed set - the ticket's examples are illustrative, not exhaustive.
     */
    private String skills;

    /** Days per event this helper can help on (ticket #66). */
    @Builder.Default
    @OneToMany(mappedBy = "helper", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<HelperAvailability> availabilities = new ArrayList<>();
}
