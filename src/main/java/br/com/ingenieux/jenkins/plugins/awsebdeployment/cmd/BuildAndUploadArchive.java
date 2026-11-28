/*
 * Copyright 2011 ingenieux Labs
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */

package br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd;

import br.com.ingenieux.jenkins.plugins.awsebdeployment.Utils;
import hudson.FilePath;
import hudson.util.DirScanner;
import org.apache.commons.io.FileUtils;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.File;
import java.io.OutputStream;
import java.nio.file.Files;

import static org.apache.commons.lang3.StringUtils.isBlank;

/**
 * Builds and Uploads the Zip Archive
 */
public class BuildAndUploadArchive extends DeployerCommand {
    private File localArchive = null;

    @Override
    public boolean perform() throws Exception {
        // Assigned before it is filled, so that release() deletes it even if packaging fails
        localArchive = Files.createTempFile("awseb-", ".zip").toFile();

        fill(localArchive, c.getRootFileObject());

        log("Using archive '%s'", localArchive.getAbsolutePath());

        if (isBlank(c.config.getBucketName())) {
            log("bucketName not set. Calling createStorageLocation");

            c.config.setBucketName(c.getAwseb().createStorageLocation().s3Bucket());

            log("Using s3 Bucket '%s'", c.config.getBucketName());
        }

        c.setObjectKey(Utils.formatPath("%s/%s-%s.zip", c.config.getKeyPrefix(), c.config.getApplicationName(),
                c.getVersionLabel()));

        c.setS3ObjectPath("s3://" + Utils.formatPath("%s/%s", c.config.getBucketName(), c.getObjectKey()));

        log("Uploading file %s as %s", localArchive.getName(), c.getS3ObjectPath());

        c.getS3().putObject(
                PutObjectRequest.builder().bucket(c.config.getBucketName()).key(c.getObjectKey()).build(),
                localArchive.toPath());

        return false;
    }

    @Override
    public void release() {
        if (null != localArchive && localArchive.exists()) {
            log("Cleaning up temporary file %s", localArchive.getAbsolutePath());

            FileUtils.deleteQuietly(localArchive);
        }
    }

    private void fill(File resultFile, FilePath rootFileObject) throws Exception {
        if (!rootFileObject.isDirectory()) {
            log("Root File Object is a file. We assume its a zip file, which is okay.");

            try (OutputStream os = Files.newOutputStream(resultFile.toPath())) {
                rootFileObject.copyTo(os);
            }
        } else {
            log("Zipping contents of Root File Object (%s) into tmp file %s (includes=%s, excludes=%s)",
                    rootFileObject.getName(), resultFile.getName(),
                    c.getConfig().getIncludes(), c.getConfig().getExcludes());

            try (OutputStream os = Files.newOutputStream(resultFile.toPath())) {
                rootFileObject.zip(os,
                        new DirScanner.Glob(c.getConfig().getIncludes(),
                                c.getConfig().getExcludes()));
            }
        }
    }
}
