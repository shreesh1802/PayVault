package com.payvault.service;

import java.util.List;

public record ImportResult(List<String> createdAccounts, List<String> errors)
{}