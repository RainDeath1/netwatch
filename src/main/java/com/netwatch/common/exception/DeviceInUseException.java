
package com.netwatch.common.exception;

public class DeviceInUseException extends RuntimeException {

    public DeviceInUseException(Long id, Throwable cause) {
        super("Device " + id
                        + " cannot be deleted because it has related records",
                cause);
    }
}
