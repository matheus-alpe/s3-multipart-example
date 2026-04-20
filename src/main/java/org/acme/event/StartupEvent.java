package org.acme.event;

import org.acme.service.S3Service;
import org.jboss.logging.Logger;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

@ApplicationScoped
public class StartupEvent {
  private static final Logger LOG = Logger.getLogger(StartupEvent.class);
  private final S3Service s3Service;

  @Inject
  public StartupEvent(S3Service s3Service) {
    this.s3Service = s3Service;
  }

  void onStart(@Observes io.quarkus.runtime.StartupEvent ev) {
    LOG.info("Application starting... Ensuring S3 bucket exists.");
    s3Service.createBucketIfNotExists();
  }
}
