package lab2.protocol;

public final class Protocol {
    private Protocol() {}

    // Client/Provider Commands
    public static final String CMD_ROLE = "ROLE";
    public static final String CMD_MENU = "MENU";
    public static final String CMD_ORDER = "ORDER";
    public static final String CMD_DELIVERY = "DELIVERY";
    public static final String CMD_STATUS = "STATUS";
    public static final String CMD_QUIT = "QUIT";
    public static final String CMD_EXIT = "EXIT";

    // Roles
    public static final String ROLE_CLIENT = "client";
    public static final String ROLE_PROVIDER = "provider";

    // Server Responses
    public static final String RESP_OK = "OK";
    public static final String RESP_MENU = "MENU";
    public static final String RESP_ORDER_ACCEPTED = "ORDER_ACCEPTED";
    public static final String RESP_ORDER_REFUSED = "ORDER_REFUSED";
    public static final String RESP_ORDER_READY = "ORDER_READY";
    public static final String RESP_ORDER_CANCELLED = "ORDER_CANCELLED";
    public static final String RESP_DELIVERY_ACCEPTED = "DELIVERY_ACCEPTED";
    public static final String RESP_ALERT_LOW_STOCK = "ALERT LOW_STOCK";
    public static final String RESP_ERROR = "ERROR";
    public static final String RESP_BYE = "BYE";

    // Low stock threshold
    public static final int LOW_STOCK_THRESHOLD = 5;
}

