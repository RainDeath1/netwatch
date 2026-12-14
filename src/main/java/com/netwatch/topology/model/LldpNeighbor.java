
package com.netwatch.topology.model;

public record LldpNeighbor(

        long timeMark,

        int localPortNumber,

        int remoteIndex,

        Identifier localPort,

        String localPortDescription,

        Identifier remoteChassis,

        Identifier remotePort,

        String remotePortDescription,

        String remoteSystemName

) {

    public record Identifier(

            Integer subtype,

            String hexValue,

            String displayValue

    ) {
    }
}
