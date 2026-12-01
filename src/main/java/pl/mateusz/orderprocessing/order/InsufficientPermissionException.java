package pl.mateusz.orderprocessing.order;

public class InsufficientPermissionException extends RuntimeException{
    public InsufficientPermissionException(String message) {
        super(message);
    }
}
