package com.thinklab.domain.exception;

import com.thinklab.kit.domain.BusinessException;

/** The key is good, and the plan of its company does not include AI assistants. */
public class PlanWithoutAssistantException extends BusinessException {

    private static final String ERROR_CODE = "ERR-PLAN-00403";

    public PlanWithoutAssistantException() {
        super(ERROR_CODE, "Your plan does not include AI assistants.");
    }
}
