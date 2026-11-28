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

package br.com.ingenieux.jenkins.plugins.awsebdeployment;

import java.io.PrintStream;
import java.io.Serializable;

import br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd.DeployerChain;
import br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd.DeployerContext;
import br.com.ingenieux.jenkins.plugins.awsebdeployment.cmd.DeploymentResult;
import jenkins.security.MasterToSlaveCallable;

public class SlaveDeployerCallable extends MasterToSlaveCallable<DeploymentResult, Exception>
    implements Serializable {

  private static final long serialVersionUID = 1L;

  final DeployerContext deployerContext;

  public SlaveDeployerCallable(DeployerContext deployerContext) {
    this.deployerContext = deployerContext;
  }

  @Override
  public DeploymentResult call() throws Exception {
    DeployerChain deployerChain = new DeployerChain(deployerContext);

    try {
      return deployerChain.perform();
    } finally {
      // On an agent the build log is buffered: without this the last lines can show up late, or after
      // the stack trace of whatever made the chain fail
      PrintStream logger = deployerContext.getLogger();

      if (null != logger) {
        logger.flush();
      }
    }
  }
}
