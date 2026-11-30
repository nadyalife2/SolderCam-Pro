#!/system/bin/sh
set -e
T_HOME="/data/data/com.termux/files/home"
mkdir -p "$T_HOME/config"
mkdir -p "$T_HOME/scripts"
cp /data/local/tmp/omni_fast_router_v4_9.py "$T_HOME/omni_fast_router_v4_9.py"
cp /data/local/tmp/omni_fast_router_v4_9.py "$T_HOME/scripts/omni_fast_router_v4_9.py"
cp /data/local/tmp/cluster.env "$T_HOME/config/cluster.env"
cp /data/local/tmp/omni_knowledge.db "$T_HOME/omni_knowledge.db"
cp /data/local/tmp/skill_registry.db "$T_HOME/skill_registry.db"
chmod 755 "$T_HOME/omni_fast_router_v4_9.py"
chmod 755 "$T_HOME/scripts/omni_fast_router_v4_9.py"
echo "INSTALL_SUCCESS"
