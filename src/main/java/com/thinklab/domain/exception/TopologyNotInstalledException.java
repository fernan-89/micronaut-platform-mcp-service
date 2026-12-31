package com.thinklab.domain.exception;

import com.thinklab.kit.domain.BusinessException;

/** The edition that runs does not have the topology, the only one that knows what depends on what. */
public class TopologyNotInstalledException extends BusinessException {

    private static final String ERROR_CODE = "ERR-MCP-00404";

    public TopologyNotInstalledException() {
        super(ERROR_CODE, "This edition of ThinkLab has no topology, so it does not know what depends on what.");
    }
}
