package pos.pos.demo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pos.pos.restaurant.entity.Branch;
import pos.pos.restaurant.entity.Restaurant;
import pos.pos.restaurant.entity.RestaurantAddress;
import pos.pos.restaurant.entity.RestaurantTaxProfile;
import pos.pos.restaurant.enums.AddressType;
import pos.pos.restaurant.enums.BranchStatus;
import pos.pos.restaurant.enums.RestaurantStatus;
import pos.pos.restaurant.repository.BranchRepository;
import pos.pos.restaurant.repository.RestaurantAddressRepository;
import pos.pos.restaurant.repository.RestaurantRepository;
import pos.pos.restaurant.repository.RestaurantTaxProfileRepository;
import pos.pos.role.entity.Role;
import pos.pos.role.repository.RoleRepository;
import pos.pos.security.service.PasswordService;
import pos.pos.user.entity.User;
import pos.pos.user.entity.UserRole;
import pos.pos.user.repository.UserRepository;
import pos.pos.user.repository.UserRoleRepository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Makes the demo seed's two restaurants (Oakridge Kitchen, full; Maple Bistro, empty) with their branches and one person per
 * role in each (local profile only, never in production). Made once: what people change afterwards in the app (names,
 * emails, a closed branch, a person switched off) is left as it is, like the other local seeders do.
 */
@Slf4j
@Component
@Order(150)
@Profile("local")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.demo-seed.enabled", havingValue = "true", matchIfMissing = true)
public class DemoPeopleSeeder implements CommandLineRunner {

    private static final String PASSWORD = "ChangeMe123!";

    private final RestaurantRepository restaurantRepository;
    private final BranchRepository branchRepository;
    private final RestaurantAddressRepository addressRepository;
    private final RestaurantTaxProfileRepository taxProfileRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;
    private final PasswordService passwordService;
    private final JdbcTemplate jdbc;

    @Value("${spring.jpa.properties.hibernate.default_schema:public}")
    private String schema;

    @Override
    @Transactional
    public void run(String... args) {
        try {
            String passwordHash = passwordService.hash(PASSWORD);
            Map<UUID, User> people = DemoPeople.people().stream()
                    .collect(Collectors.toMap(DemoPeople.Person::id, person -> ensurePerson(person, passwordHash)));
            for (DemoPeople.Restaurant spec : DemoPeople.restaurants()) {
                UUID ownerId = DemoPeople.people().stream()
                        .filter(person -> person.restaurantId().equals(spec.id()) && person.role().name().equals("OWNER"))
                        .map(DemoPeople.Person::id)
                        .findFirst()
                        .orElseThrow();
                Restaurant restaurant = ensureRestaurant(spec, ownerId);
                if (restaurant.getDeletedAt() != null) {
                    continue;
                }
                Map<String, Branch> branches = ensureBranches(restaurant, spec);
                ensureAddressAndTax(restaurant, spec);
                DemoPeople.people().stream()
                        .filter(person -> person.restaurantId().equals(spec.id()))
                        .forEach(person -> giveBranch(people.get(person.id()), branches.get(person.branchCode())));
            }
            log.info("Demo seed: restaurants Oakridge Kitchen (full) and Maple Bistro (empty) ready; people full.* and empty.*");
        } catch (RuntimeException e) {
            log.warn("Demo seed: restaurants and people were not made: {}", e.getMessage(), e);
        }
    }

    private User ensurePerson(DemoPeople.Person spec, String passwordHash) {
        Role role = roleRepository.findByCode(spec.role().name()).orElseThrow();
        Optional<User> found = userRepository.findById(spec.id())
                .or(() -> userRepository.findByUsernameAndDeletedAtIsNull(spec.username()));
        User user = found.orElseGet(() -> {
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            return userRepository.save(User.builder()
                    .id(spec.id())
                    .email(spec.email())
                    .username(spec.username())
                    .passwordHash(passwordHash)
                    .firstName(spec.firstName())
                    .lastName(spec.lastName())
                    .restaurantId(spec.restaurantId())
                    .status("ACTIVE")
                    .isActive(true)
                    .emailVerified(true)
                    .emailVerifiedAt(now)
                    .phoneVerified(false)
                    .failedLoginAttempts(0)
                    .pinEnabled(false)
                    .pinAttempts(0)
                    .passwordUpdatedAt(now)
                    .build());
        });
        // Only someone with no role gets theirs: a role changed in the app stays.
        if (userRoleRepository.findByUserId(user.getId()).isEmpty()) {
            userRoleRepository.save(UserRole.builder().userId(user.getId()).roleId(role.getId()).build());
        }
        return user;
    }

    private Restaurant ensureRestaurant(DemoPeople.Restaurant spec, UUID ownerId) {
        return restaurantRepository.findById(spec.id())
                .or(() -> restaurantRepository.findBySlugAndDeletedAtIsNull(spec.slug()))
                .orElseGet(() -> {
                    Integer last = jdbc.queryForObject(
                            "select coalesce(max(display_order), 0) from " + schema + ".restaurants", Integer.class);
                    Restaurant restaurant = new Restaurant();
                    restaurant.setId(spec.id());
                    restaurant.setName(spec.name());
                    restaurant.setLegalName(spec.legalName());
                    restaurant.setCode(spec.code());
                    restaurant.setSlug(spec.slug());
                    restaurant.setDescription(spec.description());
                    restaurant.setEmail(spec.email());
                    restaurant.setPhone(spec.phone());
                    restaurant.setWebsite(spec.website());
                    restaurant.setCurrency("GBP");
                    restaurant.setTimezone("Europe/London");
                    restaurant.setOwnerId(ownerId);
                    restaurant.setActive(true);
                    restaurant.setStatus(RestaurantStatus.ACTIVE);
                    restaurant.setDisplayOrder(last == null ? 1 : last + 1);
                    return restaurantRepository.save(restaurant);
                });
    }

    private Map<String, Branch> ensureBranches(Restaurant restaurant, DemoPeople.Restaurant spec) {
        Map<String, Branch> existing = branchRepository.findAllByRestaurantIdAndDeletedAtIsNull(restaurant.getId()).stream()
                .collect(Collectors.toMap(Branch::getCode, Function.identity(), (a, b) -> a));
        for (DemoPeople.Branch branchSpec : spec.branches()) {
            if (existing.containsKey(branchSpec.code())) {
                continue;
            }
            Branch branch = new Branch();
            branch.setRestaurant(restaurant);
            branch.setName(branchSpec.name());
            branch.setCode(branchSpec.code());
            branch.setPhone(branchSpec.phone());
            branch.setDescription(branchSpec.description());
            branch.setActive(true);
            branch.setStatus(BranchStatus.ACTIVE);
            existing.put(branchSpec.code(), branchRepository.save(branch));
        }
        return existing;
    }

    private void ensureAddressAndTax(Restaurant restaurant, DemoPeople.Restaurant spec) {
        if (!addressRepository.existsByRestaurantIdAndDeletedAtIsNull(restaurant.getId())) {
            RestaurantAddress address = new RestaurantAddress();
            address.setRestaurant(restaurant);
            address.setAddressType(AddressType.PHYSICAL);
            address.setStreetLine1(spec.street());
            address.setCity(spec.city());
            address.setPostalCode(spec.postalCode());
            address.setCountry("United Kingdom");
            address.setPrimary(true);
            addressRepository.save(address);
        }
        if (!taxProfileRepository.existsByRestaurantIdAndIsDefaultTrueAndDeletedAtIsNull(restaurant.getId())) {
            RestaurantTaxProfile taxProfile = new RestaurantTaxProfile();
            taxProfile.setRestaurant(restaurant);
            taxProfile.setCountry("United Kingdom");
            taxProfile.setVatNumber(spec.vatNumber());
            taxProfile.setDefault(true);
            taxProfileRepository.save(taxProfile);
        }
    }

    // A branch chosen in the app is kept.
    private void giveBranch(User user, Branch branch) {
        if (user == null || branch == null || user.getDefaultBranchId() != null) {
            return;
        }
        user.setDefaultBranchId(branch.getId());
        userRepository.save(user);
    }

}
