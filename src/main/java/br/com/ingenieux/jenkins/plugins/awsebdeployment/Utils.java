/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package br.com.ingenieux.jenkins.plugins.awsebdeployment;

import hudson.FilePath;
import org.apache.commons.lang3.StringUtils;
import org.jenkinsci.plugins.tokenmacro.MacroEvaluationException;
import org.jenkinsci.plugins.tokenmacro.TokenMacro;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import hudson.model.Run;
import hudson.model.TaskListener;

public class Utils implements Constants {

    private static String VERSION = DEFAULT_VERSION;

    public static String formatPath(String mask, Object... args) {
        return strip(String.format(mask, args).replaceAll("(\\/{2,})", "/"));
    }

    private static String strip(String str) {
        return StringUtils.strip(str, "/ ");
    }

    public static String getVersion() {
        if (DEFAULT_VERSION.equals(VERSION)) {
            try (InputStream is = Utils.class.getResourceAsStream("version.properties")) {
                Properties p = new Properties();

                p.load(is);

                VERSION = p.getProperty("awseb-deployer-plugin.version");

            } catch (Exception exc) {
                throw new RuntimeException(exc);
            }
        }

        return VERSION;
    }

    public static class Replacer {

        Run<?, ?> build;
        TaskListener listener;
        FilePath workspace;

        public Replacer(Run<?, ?> build, FilePath workspace, TaskListener listener )
        {
            this.build = build;
            this.listener = listener;
            this.workspace = workspace;
        }

        public String r( String value )
            throws MacroEvaluationException, IOException, InterruptedException
        {
            // Pipeline calls leave out what they do not set
            if (null == value) {
                return null;
            }

            return strip( TokenMacro.expandAll(build, workspace, listener, value ) );
        }
    }

}
