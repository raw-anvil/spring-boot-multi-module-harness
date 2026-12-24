package harness;

import java.util.Map;

public final class ExtensionLayout {
    private ExtensionLayout() {}

    public static final Map<String, String> PACKAGES = Map.of(
            "client-customer", "infra.customer",
            "client-ai", "infra.ai",
            "client-mail", "infra.mail",
            "messaging", "infra.messaging",
            "worker", "worker",
            "batch", "batch");
}
