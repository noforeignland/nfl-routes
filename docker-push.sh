if [ $# -eq 0 ]
  then
    echo "Usage: docker-push.sh TAG"
    exit 0
fi

echo "*** PUSHING NFL-ROUTES:$1 TO DOCKER HUB ***"
docker push noforeignland/nfl-routes:"$1"
