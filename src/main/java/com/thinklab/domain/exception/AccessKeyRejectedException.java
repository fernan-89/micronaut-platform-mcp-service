package com.thinklab.domain.exception;

import com.thinklab.kit.domain.BusinessException;

/** The access key is missing, unknown, expired or cancelled. Which of them it is, is never said. */
public class AccessKeyRejectedException extends BusinessException {

    private static final String ERROR_CODE = "ERR-MCP-00401";

    public AccessKeyRejectedException() {
        super(ERROR_CODE, "A valid access key is required. Create one in ThinkLab and send it as a bearer token.");
    }
}
