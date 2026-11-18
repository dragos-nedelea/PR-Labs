package lab2.server;

import java.util.Optional;

public enum Product {
    COFFEE("coffee", 4),
    TEA("tea", 3),
    CROISSANT("croissant", 2);

    private final String name;
    private final int preparationTimeSeconds;

    Product(String name, int preparationTimeSeconds) {
        this.name = name;
        this.preparationTimeSeconds = preparationTimeSeconds;
    }

    public String getName() {
        return name;
    }

    public int getPreparationTimeSeconds() {
        return preparationTimeSeconds;
    }

    public static Optional<Product> fromString(String text) {
        if (text == null) return Optional.empty();
        String normalized = text.trim().toLowerCase();
        for (Product p : values()) {
            if (p.name.equals(normalized)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }
}

