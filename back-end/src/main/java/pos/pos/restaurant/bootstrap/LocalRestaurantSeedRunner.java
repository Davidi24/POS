package pos.pos.restaurant.bootstrap;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pos.pos.exception.role.RoleNotFoundException;
import pos.pos.role.entity.Role;
import pos.pos.role.repository.RoleRepository;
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
import pos.pos.security.rbac.AppRole;
import pos.pos.security.service.PasswordService;
import pos.pos.user.entity.User;
import pos.pos.user.entity.UserRole;
import pos.pos.user.repository.UserRepository;
import pos.pos.user.repository.UserRoleRepository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
@Order(100)
@Profile("local")
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "app.bootstrap.sample-restaurants.enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class LocalRestaurantSeedRunner implements CommandLineRunner {

    public static final UUID DEMO_BISTRO_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    public static final UUID DEMO_PIZZA_ID = UUID.fromString("10000000-0000-0000-0000-000000000002");
    public static final UUID DEMO_CAFE_ID = UUID.fromString("10000000-0000-0000-0000-000000000003");

    public static final UUID DEMO_BISTRO_OWNER_ID = UUID.fromString("10000000-0000-0000-0000-000000000101");
    public static final UUID DEMO_PIZZA_OWNER_ID = UUID.fromString("10000000-0000-0000-0000-000000000102");
    public static final UUID DEMO_CAFE_OWNER_ID = UUID.fromString("10000000-0000-0000-0000-000000000103");
    public static final UUID DEMO_OWNER_USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000201");
    public static final UUID DEMO_CO_OWNER_USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000202");
    public static final UUID DEMO_ADMIN_USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000203");
    public static final UUID DEMO_MANAGER_USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000204");
    public static final UUID DEMO_WAITER_USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000205");
    public static final UUID DEMO_KITCHEN_USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000206");

    private static final Logger logger = LoggerFactory.getLogger(LocalRestaurantSeedRunner.class);
    private static final String DEMO_PASSWORD = "ChangeMe123!";

    private final RestaurantRepository restaurantRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;
    private final PasswordService passwordService;
    private final BranchRepository branchRepository;
    private final RestaurantAddressRepository restaurantAddressRepository;
    private final RestaurantTaxProfileRepository restaurantTaxProfileRepository;

    @Override
    @Transactional
    public void run(String... args) {
        Role ownerRole = roleRepository.findByCode(AppRole.OWNER.name())
                .filter(Role::isActive)
                .orElseThrow(RoleNotFoundException::new);

        List<SeededRestaurant> restaurants = sampleRestaurants().stream()
                .map(spec -> seedRestaurant(spec, ownerRole))
                .toList();
        List<User> demoUsers = seedDemoRoleUsers(DEMO_BISTRO_ID);
        restaurants.forEach(seed -> giveMainBranch(seed.owner()));
        demoUsers.forEach(this::giveMainBranch);

        logger.info("Local sample restaurants ready. Use these ids for menu-related development data:");
        restaurants.forEach(seed -> logger.info(
                " - {} | {} | slug={} | code={} | owner={}",
                seed.restaurant().getId(),
                seed.restaurant().getName(),
                seed.restaurant().getSlug(),
                seed.restaurant().getCode(),
                seed.owner().getUsername()
        ));
        logger.info("Local demo role accounts ready: {}", demoUsers.stream().map(User::getUsername).toList());
    }

    // A demo person without a branch gets their restaurant's MAIN branch, or the POS and KDS stay hidden for them on a fresh
    // database. One chosen in the app is kept.
    private void giveMainBranch(User user) {
        if (user.getDefaultBranchId() != null || user.getRestaurantId() == null) {
            return;
        }
        List<Branch> branches = branchRepository.findAllByRestaurantIdAndDeletedAtIsNull(user.getRestaurantId());
        branches.stream()
                .filter(branch -> "MAIN".equals(branch.getCode()))
                .findFirst()
                .or(() -> branches.stream().findFirst())
                .ifPresent(branch -> {
                    user.setDefaultBranchId(branch.getId());
                    userRepository.save(user);
                });
    }

    private SeededRestaurant seedRestaurant(SampleRestaurantSpec spec, Role ownerRole) {
        User owner = ensureOwner(spec.owner(), spec.id(), ownerRole);
        Restaurant restaurant = ensureRestaurant(spec, owner.getId());
        ensureDemoSetup(restaurant, spec);
        if (!Objects.equals(owner.getRestaurantId(), restaurant.getId())) {
            owner.setRestaurantId(restaurant.getId());
            owner = userRepository.save(owner);
        }

        return new SeededRestaurant(restaurant, owner);
    }

    private User ensureOwner(SampleOwnerSpec spec, UUID restaurantId, Role ownerRole) {
        User owner = userRepository.findById(spec.id())
                .or(() -> userRepository.findByEmailAndDeletedAtIsNull(spec.email()))
                .or(() -> userRepository.findByUsernameAndDeletedAtIsNull(spec.username()))
                .map(existing -> restoreOwnerIfNeeded(existing, spec, restaurantId))
                .orElseGet(() -> createOwner(spec, restaurantId));

        if (!userRoleRepository.existsByUserIdAndRoleId(owner.getId(), ownerRole.getId())) {
            userRoleRepository.save(UserRole.builder()
                    .userId(owner.getId())
                    .roleId(ownerRole.getId())
                    .build());
        }

        return owner;
    }

    private User restoreOwnerIfNeeded(User owner, SampleOwnerSpec spec, UUID restaurantId) {
        if (isSeedOwnerReady(owner, spec, restaurantId)) {
            return owner;
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        owner.setRestaurantId(restaurantId);
        owner.setStatus("ACTIVE");
        owner.setActive(true);
        owner.setDeletedAt(null);
        owner.setEmailVerified(true);
        if (owner.getEmailVerifiedAt() == null) {
            owner.setEmailVerifiedAt(now);
        }
        owner.setPhoneVerified(spec.phone() != null);
        if (spec.phone() != null && owner.getPhoneVerifiedAt() == null) {
            owner.setPhoneVerifiedAt(now);
        }
        if (owner.getPasswordHash() == null || owner.getPasswordHash().isBlank()) {
            owner.setPasswordHash(passwordService.hash(DEMO_PASSWORD));
        }
        if (owner.getPasswordUpdatedAt() == null) {
            owner.setPasswordUpdatedAt(now);
        }

        return userRepository.save(owner);
    }

    private boolean isSeedOwnerReady(User owner, SampleOwnerSpec spec, UUID restaurantId) {
        return owner.getDeletedAt() == null
                && owner.isActive()
                && "ACTIVE".equals(owner.getStatus())
                // Email, username, name and phone stay as changed in the app (Profile), never put back (user, 2026-11-18).
                && Objects.equals(owner.getRestaurantId(), restaurantId)
                && owner.isEmailVerified();
    }

    private User createOwner(SampleOwnerSpec spec, UUID restaurantId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return userRepository.save(User.builder()
                .id(spec.id())
                .email(spec.email())
                .username(spec.username())
                .passwordHash(passwordService.hash(DEMO_PASSWORD))
                .firstName(spec.firstName())
                .lastName(spec.lastName())
                .phone(spec.phone())
                .restaurantId(restaurantId)
                .status("ACTIVE")
                .isActive(true)
                .emailVerified(true)
                .emailVerifiedAt(now)
                .phoneVerified(spec.phone() != null)
                .phoneVerifiedAt(spec.phone() != null ? now : null)
                .failedLoginAttempts(0)
                .pinEnabled(false)
                .pinAttempts(0)
                .passwordUpdatedAt(now)
                .build());
    }

    private List<User> seedDemoRoleUsers(UUID restaurantId) {
        return sampleUsers().stream()
                .map(spec -> seedDemoUser(spec, restaurantId))
                .toList();
    }

    private User seedDemoUser(SampleUserSpec spec, UUID restaurantId) {
        Role role = roleRepository.findByCode(spec.role().name())
                .filter(Role::isActive)
                .orElseThrow(RoleNotFoundException::new);

        User user = userRepository.findById(spec.id())
                .or(() -> userRepository.findByEmailAndDeletedAtIsNull(spec.email()))
                .or(() -> userRepository.findByUsernameAndDeletedAtIsNull(spec.username()))
                .map(existing -> restoreDemoUserIfNeeded(existing, spec, restaurantId))
                .orElseGet(() -> createDemoUser(spec, restaurantId));

        if (!userRoleRepository.existsByUserIdAndRoleId(user.getId(), role.getId())) {
            userRoleRepository.save(UserRole.builder()
                    .userId(user.getId())
                    .roleId(role.getId())
                    .build());
        }

        return user;
    }

    private User restoreDemoUserIfNeeded(User user, SampleUserSpec spec, UUID restaurantId) {
        if (isDemoUserReady(user, spec, restaurantId)) {
            return user;
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        user.setRestaurantId(restaurantId);
        user.setStatus("ACTIVE");
        user.setActive(true);
        user.setDeletedAt(null);
        user.setEmailVerified(true);
        if (user.getEmailVerifiedAt() == null) {
            user.setEmailVerifiedAt(now);
        }
        user.setPhoneVerified(false);
        user.setPhoneVerifiedAt(null);
        if (user.getPasswordHash() == null || user.getPasswordHash().isBlank()) {
            user.setPasswordHash(passwordService.hash(DEMO_PASSWORD));
        }
        if (user.getPasswordUpdatedAt() == null) {
            user.setPasswordUpdatedAt(now);
        }

        return userRepository.save(user);
    }

    private boolean isDemoUserReady(User user, SampleUserSpec spec, UUID restaurantId) {
        return user.getDeletedAt() == null
                && user.isActive()
                && "ACTIVE".equals(user.getStatus())
                // Email, username and name stay as changed in the app (Profile), never put back (user, 2026-11-18).
                && Objects.equals(user.getRestaurantId(), restaurantId)
                && user.isEmailVerified();
    }

    private User createDemoUser(SampleUserSpec spec, UUID restaurantId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return userRepository.save(User.builder()
                .id(spec.id())
                .email(spec.email())
                .username(spec.username())
                .passwordHash(passwordService.hash(DEMO_PASSWORD))
                .firstName(spec.firstName())
                .lastName(spec.lastName())
                .restaurantId(restaurantId)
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
    }

    // Created once. Afterwards the demo restaurants are left exactly as people changed them in the app (name,
    // currency, time zone, closed or removed), so the Restaurant screens can be tried out locally.
    private Restaurant ensureRestaurant(SampleRestaurantSpec spec, UUID ownerId) {
        return restaurantRepository.findById(spec.id())
                .or(() -> restaurantRepository.findBySlugAndDeletedAtIsNull(spec.slug()))
                .orElseGet(() -> createRestaurant(spec, ownerId));
    }

    // Each demo restaurant gets a branch, an address and a tax profile the first time, like a real one set up in the app.
    private void ensureDemoSetup(Restaurant restaurant, SampleRestaurantSpec spec) {
        if (restaurant.getDeletedAt() != null) {
            return;
        }
        if (branchRepository.countByRestaurantIdAndDeletedAtIsNull(restaurant.getId()) == 0) {
            Branch branch = new Branch();
            branch.setRestaurant(restaurant);
            branch.setName("Main Branch");
            branch.setCode("MAIN");
            branch.setPhone(spec.phone());
            branch.setActive(true);
            branch.setStatus(BranchStatus.ACTIVE);
            branchRepository.save(branch);
        }
        if (!restaurantAddressRepository.existsByRestaurantIdAndDeletedAtIsNull(restaurant.getId())) {
            RestaurantAddress address = new RestaurantAddress();
            address.setRestaurant(restaurant);
            address.setAddressType(AddressType.PHYSICAL);
            address.setStreetLine1(spec.street());
            address.setCity(spec.city());
            address.setPostalCode(spec.postalCode());
            address.setCountry(spec.country());
            address.setPrimary(true);
            restaurantAddressRepository.save(address);
        }
        if (!restaurantTaxProfileRepository.existsByRestaurantIdAndIsDefaultTrueAndDeletedAtIsNull(restaurant.getId())) {
            RestaurantTaxProfile taxProfile = new RestaurantTaxProfile();
            taxProfile.setRestaurant(restaurant);
            taxProfile.setCountry(spec.country());
            taxProfile.setVatNumber(spec.vatNumber());
            taxProfile.setDefault(true);
            restaurantTaxProfileRepository.save(taxProfile);
        }
    }

    private Restaurant createRestaurant(SampleRestaurantSpec spec, UUID ownerId) {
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
        restaurant.setCurrency(spec.currency());
        restaurant.setTimezone(spec.timezone());
        restaurant.setOwnerId(ownerId);
        restaurant.setActive(true);
        restaurant.setStatus(RestaurantStatus.ACTIVE);
        return restaurantRepository.save(restaurant);
    }

    private List<SampleRestaurantSpec> sampleRestaurants() {
        return List.of(
                new SampleRestaurantSpec(
                        DEMO_BISTRO_ID,
                        "Local Demo Bistro",
                        "Local Demo Bistro LLC",
                        "LOCAL_DEMO_BISTRO",
                        "local-demo-bistro",
                        "Seeded local restaurant for menu and restaurant-linked development data.",
                        "bistro@pos.local",
                        "+355690100001",
                        "https://bistro.pos.local",
                        "EUR",
                        "Europe/Tirane",
                        "Rruga e Durrësit 12", "Tirana", "1001", "Albania", "AL-DEMO-L91234567A",
                        new SampleOwnerSpec(
                                DEMO_BISTRO_OWNER_ID,
                                "bistro.owner@pos.local",
                                "demo.bistro.owner",
                                "Bistro",
                                "Owner",
                                "+355690200001"
                        )
                ),
                new SampleRestaurantSpec(
                        DEMO_PIZZA_ID,
                        "Local Demo Pizza",
                        "Local Demo Pizza LLC",
                        "LOCAL_DEMO_PIZZA",
                        "local-demo-pizza",
                        "Seeded local restaurant with a second stable restaurant id for local testing.",
                        "pizza@pos.local",
                        "+355690100002",
                        "https://pizza.pos.local",
                        "EUR",
                        "Europe/Rome",
                        "Via Roma 21", "Rome", "00184", "Italy", "IT-DEMO-01234567890",
                        new SampleOwnerSpec(
                                DEMO_PIZZA_OWNER_ID,
                                "pizza.owner@pos.local",
                                "demo.pizza.owner",
                                "Pizza",
                                "Owner",
                                "+355690200002"
                        )
                ),
                new SampleRestaurantSpec(
                        DEMO_CAFE_ID,
                        "Local Demo Cafe",
                        "Local Demo Cafe LLC",
                        "LOCAL_DEMO_CAFE",
                        "local-demo-cafe",
                        "Seeded local restaurant for lightweight menu and reporting experiments.",
                        "cafe@pos.local",
                        "+355690100003",
                        "https://cafe.pos.local",
                        "USD",
                        "America/New_York",
                        "350 5th Ave", "New York", "10118", "United States", "US-DEMO-12-3456789",
                        new SampleOwnerSpec(
                                DEMO_CAFE_OWNER_ID,
                                "cafe.owner@pos.local",
                                "demo.cafe.owner",
                                "Cafe",
                                "Owner",
                                "+355690200003"
                        )
                )
        );
    }

    private List<SampleUserSpec> sampleUsers() {
        return List.of(
                new SampleUserSpec(
                        DEMO_OWNER_USER_ID,
                        "owner@pos.local",
                        "owner",
                        "Demo",
                        "Owner",
                        AppRole.OWNER
                ),
                new SampleUserSpec(
                        DEMO_CO_OWNER_USER_ID,
                        "co-owner@pos.local",
                        "co-owner",
                        "Demo",
                        "Co-Owner",
                        AppRole.CO_OWNER
                ),
                new SampleUserSpec(
                        DEMO_ADMIN_USER_ID,
                        "restaurant.admin@pos.local",
                        "restaurant.admin",
                        "Demo",
                        "Admin",
                        AppRole.ADMIN
                ),
                new SampleUserSpec(
                        DEMO_MANAGER_USER_ID,
                        "manager@pos.local",
                        "manager",
                        "Demo",
                        "Manager",
                        AppRole.MANAGER
                ),
                new SampleUserSpec(
                        DEMO_WAITER_USER_ID,
                        "waiter@pos.local",
                        "waiter",
                        "Demo",
                        "Waiter",
                        AppRole.WAITER
                ),
                new SampleUserSpec(
                        DEMO_KITCHEN_USER_ID,
                        "kitchen@pos.local",
                        "kitchen",
                        "Demo",
                        "Kitchen",
                        AppRole.KITCHEN
                )
        );
    }

    private record SeededRestaurant(Restaurant restaurant, User owner) {
    }

    private record SampleRestaurantSpec(
            UUID id,
            String name,
            String legalName,
            String code,
            String slug,
            String description,
            String email,
            String phone,
            String website,
            String currency,
            String timezone,
            String street,
            String city,
            String postalCode,
            String country,
            String vatNumber,
            SampleOwnerSpec owner
    ) {
    }

    private record SampleOwnerSpec(
            UUID id,
            String email,
            String username,
            String firstName,
            String lastName,
            String phone
    ) {
    }

    private record SampleUserSpec(
            UUID id,
            String email,
            String username,
            String firstName,
            String lastName,
            AppRole role
    ) {
    }
}
