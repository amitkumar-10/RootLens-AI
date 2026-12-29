package com.rootlens.backend.investigation.queue;

import java.util.UUID;

public record InvestigationJob(

        UUID incidentId,
        UUID projectId,
        UUID claimId

) {}