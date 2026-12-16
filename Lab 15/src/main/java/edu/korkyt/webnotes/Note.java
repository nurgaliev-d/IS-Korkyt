package edu.korkyt.webnotes;

import java.util.UUID;

record Note(UUID id, String title, String body) {}
